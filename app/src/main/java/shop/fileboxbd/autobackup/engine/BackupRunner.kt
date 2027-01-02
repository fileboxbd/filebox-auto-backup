package shop.fileboxbd.autobackup.engine

import shop.fileboxbd.autobackup.telegram.TransferProgress

import android.os.Environment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.LocalFile
import shop.fileboxbd.autobackup.data.db.RemoteCopy
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.scan.FolderScanner
import shop.fileboxbd.autobackup.scan.Hasher
import shop.fileboxbd.autobackup.telegram.FileSource
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.NoSpaceException
import shop.fileboxbd.autobackup.telegram.TdClient
import shop.fileboxbd.autobackup.telegram.TdException
import shop.fileboxbd.autobackup.telegram.TdReady
import shop.fileboxbd.autobackup.telegram.Uploader
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** CONNECTING: Telegram had not opened yet, which is not a logout. */
enum class RunOutcome { DONE, BUSY, RETRY_LATER, MORE, CONNECTING, WAIT_WIFI, BUDGET_USED, LOGGED_OUT, NO_PERMISSION, FLOOD_WAIT, NO_SPACE }

/**
 * One slice of backup work. A worker gets about 10 minutes, so this stops at [deadline],
 * saves after every file, and says whether more is left for the next worker (section 7).
 */
@Singleton
class BackupRunner @Inject constructor(
    private val td: TdClient,
    private val groups: GroupRepo,
    private val uploader: Uploader,
    private val scanner: FolderScanner,
    private val folders: FolderDao,
    private val files: FileDao,
    private val remote: RemoteDao,
    private val budget: DataBudget,
    private val device: WaDevice,
    private val kv: KeyValueStore,
    private val index: shop.fileboxbd.autobackup.telegram.IndexSync,
) {
    private val running = kotlinx.coroutines.sync.Mutex()

    /** Two jobs at once would send the same files twice, so the second one steps back. */
    suspend fun run(deadline: Long, scanFirst: Boolean = true): RunOutcome {
        if (!running.tryLock()) return RunOutcome.BUSY
        return try { slice(deadline, scanFirst) } finally { Progress.idle(); running.unlock() }
    }

    private suspend fun slice(deadline: Long, scanFirst: Boolean): RunOutcome = withContext(Dispatchers.IO) {
        if (!device.hasFolderAccess()) return@withContext RunOutcome.NO_PERMISSION
        when (td.awaitReady()) {
            TdReady.READY -> Unit
            TdReady.LOGGED_OUT -> return@withContext RunOutcome.LOGGED_OUT
            TdReady.NOT_YET -> return@withContext RunOutcome.CONNECTING
        }
        scanner.ensureDefaults()
        if (scanFirst) scanner.scan()
        val metered = device.onMeteredNetwork()
        val firstDone = kv.getLong(KEY_FIRST_DONE) != null
        val mobileOn = budget.mobileOn()
        // Mobile data backup turned off: everything waits for Wi-Fi.
        if (metered && !mobileOn) return@withContext RunOutcome.WAIT_WIFI

        val chatId = groups.ensureGroup().chatId
        try {
            index.ensureKnown()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext RunOutcome.CONNECTING // the list did not come through; try again soon
        }
        val dev = kv.getString("device_id") ?: java.util.UUID.randomUUID().toString().take(8).also { kv.putString("device_id", it) }
        val byId = folders.all().associateBy { it.id }
        val storage = Environment.getExternalStorageDirectory()
        repairList(byId, storage, chatId, dev)
        // A folder that was just given a place in Telegram: what went up before moves there too.
        for (f in byId.values.filter { it.kind == "custom" && it.dest.isNotEmpty() }) {
            val key = "placed_${f.id}"
            if (kv.getString(key) == f.dest) continue
            files.inFolder(f.id).filter { it.state == FileState.VERIFIED }.forEach { x -> x.sha256?.let { index.place(it, relOf(File(f.path, x.relPath), storage), f.dest) } }
            kv.putString(key, f.dest)
        }
        val start = System.currentTimeMillis()
        // A folder with its own time waits for it; one that wants the charger waits for that.
        val ready = byId.values.filter { Schedules.due(it.schedule, it.lastRun, it.catchUp, start) && (!it.charging || device.charging()) }.map { it.id }.toSet()
        val queue = files.pending(start, QUEUE)
            .mapNotNull { f -> byId[f.folderId]?.takeIf { it.id in ready }?.let { f to it } }
            .sortedBy { (f, folder) -> Priority.rank(folder.kind, f.relPath) }

        var skippedForWifi = false
        var skippedForBudget = false
        for ((f, folder) in queue) {
            if (System.currentTimeMillis() > deadline) return@withContext RunOutcome.MORE
            if (Progress.paused.value) return@withContext RunOutcome.DONE
            if (metered && folder.rule == "wifi") {
                skippedForWifi = true
                continue
            }
            if (metered && !budget.allows(f.size)) {
                skippedForBudget = true // a big one may not fit; smaller ones still can
                continue
            }
            if (files.get(f.id)?.state == FileState.SKIPPED) continue // taken out of the queue meanwhile
            val file = File(folder.path, f.relPath)
            if (!file.isFile) {
                files.update(f.copy(deletedLocally = true))
                continue
            }
            try {
                if (!sendUnlessDropped(f, file) { backupOne(f, file, storage, chatId, dev, metered, folder.kind) }) continue
                f.let { files.get(it.id)?.sha256 }?.let { index.place(it, relOf(file, storage), folder.dest) }
            } catch (e: CancellationException) {
                files.get(f.id)?.let { files.update(it.copy(state = FileState.QUEUED)) }
                throw e
            } catch (e: TdException) {
                val wait = e.retryAfter
                if (wait != null) {
                    files.update(f.copy(state = FileState.RETRY_WAIT, nextTryAt = System.currentTimeMillis() + wait * 1000L, lastError = "flood"))
                    return@withContext RunOutcome.FLOOD_WAIT
                }
                if (e.code == 401) return@withContext RunOutcome.CONNECTING
                failed(f, e.message)
            } catch (e: NoSpaceException) {
                files.update(f.copy(state = FileState.QUEUED))
                return@withContext RunOutcome.NO_SPACE
            } catch (e: Exception) {
                failed(f, e.message ?: e.javaClass.simpleName)
            }
        }
        if (!metered && !skippedForWifi && files.pending(Long.MAX_VALUE, 1).isEmpty()) {
            kv.putLong(KEY_FIRST_DONE, System.currentTimeMillis())
        }
        kv.putLong(KEY_LAST_RUN, System.currentTimeMillis())
        if (!skippedForBudget && !skippedForWifi) byId.values.filter { it.id in ready && it.schedule != "auto" }.forEach { folders.ran(it.id, start) }
        when {
            skippedForBudget -> RunOutcome.BUDGET_USED
            skippedForWifi -> RunOutcome.WAIT_WIFI
            // Something became ready while this ran (a new photo, "send now"): go on at once.
            files.pending(System.currentTimeMillis(), QUEUE).any { it.folderId in ready } -> RunOutcome.MORE
            files.waitingRetry() > 0 -> RunOutcome.RETRY_LATER
            else -> RunOutcome.DONE
        }
    }

    /** Runs [send]; when the person takes this very file out meanwhile, stops it. False = taken out. */
    private suspend fun sendUnlessDropped(f: LocalFile, file: File, send: suspend () -> Unit): Boolean = kotlinx.coroutines.coroutineScope {
        val job = async { send() }
        val watch = launch {
            while (true) {
                kotlinx.coroutines.delay(500)
                if (Progress.drop == file.path) {
                    Progress.drop = null
                    job.cancel(DroppedException())
                    return@launch
                }
            }
        }
        try {
            job.await()
            true
        } catch (e: DroppedException) {
            files.get(f.id)?.let { files.update(it.copy(state = FileState.SKIPPED)) }
            false
        } finally {
            watch.cancel()
        }
    }

    private class DroppedException : CancellationException("dropped")

    private fun relOf(file: File, storage: File) =
        runCatching { file.relativeTo(storage).invariantSeparatorsPath }.getOrDefault(file.name)

    /**
     * Once: files marked safe earlier but missing from the list people see are put back in it,
     * and any without a real copy in Telegram are sent again.
     */
    private suspend fun repairList(byId: Map<Long, shop.fileboxbd.autobackup.data.db.SourceFolder>, storage: File, chatId: Long, dev: String) {
        if (kv.getLong(KEY_REPAIRED) != null) return
        for (f in files.allVerified()) {
            val folder = byId[f.folderId] ?: continue
            val sha = f.sha256 ?: continue
            val parts = remote.ofFile(f.id).filter { it.target == "tg_main" && it.sha256 == sha }.distinctBy { it.partNo }
            if (parts.isEmpty() || parts.size != parts.first().partTotal) {
                if (!f.deletedLocally) files.update(f.copy(state = FileState.FOUND, attempts = 0, nextTryAt = 0))
                continue
            }
            val cap = shop.fileboxbd.autobackup.core.caption.Caption("file", dev, relOf(File(folder.path, f.relPath), storage), f.size, f.mtime / 1000, sha, 1, parts.size)
            index.recordIfMissing(cap, chatId, parts.sortedBy { it.partNo }.map { it.messageId })
        }
        kv.putLong(KEY_REPAIRED, 1)
    }

    private suspend fun backupOne(f: LocalFile, file: File, storage: File, chatId: Long, dev: String, metered: Boolean, kind: String = "") {
        val size = file.length()
        val mtime = file.lastModified()
        val sha = Hasher.sha256(file)
        files.update(f.copy(size = size, mtime = mtime, sha256 = sha, state = FileState.UPLOADING))
        val now = System.currentTimeMillis()
        val existing = remote.bySha(sha).distinctBy { it.partNo }
        val path = relOf(file, storage)
        val caption = shop.fileboxbd.autobackup.core.caption.Caption("file", dev, path, size, mtime / 1000, sha, 1, maxOf(1, existing.size))
        if (existing.isNotEmpty()) {
            // Already in the group: only a new reference.
            remote.insertAll(existing.map { it.copy(id = 0, fileId = f.id, verifiedAt = now) })
            index.recordIfMissing(caption, chatId, existing.map { it.messageId })
        } else if (index.linkFromIndex(f.id, sha, now)) {
            // Found in the group's list (after a reinstall): nothing to send again.
            val parts = remote.ofFile(f.id).filter { it.target == "tg_main" }.distinctBy { it.partNo }
            index.recordIfMissing(caption.copy(partTotal = maxOf(1, parts.size)), chatId, parts.map { it.messageId })
        } else {
            val rel = path
            val r = try {
                uploader.upload(FileSource(file), rel, "file", dev, chatId) { p ->
                    val frac = when (p) {
                        is TransferProgress.Sending -> if (p.total > 0) ((p.part - 1).toFloat() + p.done.toFloat() / p.total) / p.parts else 0f
                        else -> 0f
                    }
                    Progress.show(LiveTransfer(file.name, size, frac.coerceIn(0f, 1f), file.path, kind))
                }
            } finally {
                Progress.show(null)
            }
            budget.record(size, metered)
            if (!r.verified) error("size check failed")
            remote.insertAll(
                r.parts.map {
                    RemoteCopy(fileId = f.id, sha256 = r.sha256, target = "tg_main", chatId = chatId, messageId = it.messageId, partNo = it.partNo, partTotal = r.parts.size, remoteSize = it.remoteSize, verifiedAt = now, verifyKind = "size")
                },
            )
            if (r.sha256 != sha) error("file changed while uploading")
            index.record(
                shop.fileboxbd.autobackup.core.caption.Caption("file", dev, rel, size, mtime / 1000, sha, 1, r.parts.size),
                chatId, r.parts.sortedBy { it.partNo }.map { it.messageId },
            )
        }
        // Changed while it was going up: back to FOUND next time (section 5).
        val state = if (file.length() != size || file.lastModified() != mtime) FileState.CHANGED else FileState.VERIFIED
        files.update(f.copy(size = size, mtime = mtime, sha256 = sha, state = state, lastSeen = now, attempts = 0, lastError = null))
    }

    private suspend fun failed(f: LocalFile, why: String?) {
        val attempts = f.attempts + 1
        val state = if (attempts >= MAX_ATTEMPTS) FileState.STUCK else FileState.RETRY_WAIT
        // Never given up for good: after five tries it is tried again twice a day.
        val backoff = if (attempts >= MAX_ATTEMPTS) 12L * 3600 * 1000 else 15L * 60 * 1000 * attempts
        files.update(f.copy(state = state, attempts = attempts, nextTryAt = System.currentTimeMillis() + backoff, lastError = why?.take(200)))
    }

    suspend fun lastRun(): Long? = kv.getLong(KEY_LAST_RUN)

    companion object {
        const val KEY_FIRST_DONE = "first_full_backup_done"
        const val KEY_LAST_RUN = "last_backup_run"
        private const val MAX_ATTEMPTS = 5
        /** Large, so that videos waiting for Wi-Fi never hide the photos behind them. */
        private const val QUEUE = 50_000
        private const val KEY_REPAIRED = "list_repaired_v1"
    }
}
