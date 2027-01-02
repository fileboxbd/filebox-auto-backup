package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.caption.Caption
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.RemoteCopy
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import javax.inject.Inject
import javax.inject.Singleton

data class SyncResult(val messages: Int, val files: Int, val reconnected: Int)

/**
 * Reads every caption in the backup group and rebuilds the list (section 6, test 6 of section 14):
 * after a reinstall or on a new phone nothing is uploaded twice and every file can be found again.
 */
@Singleton
class IndexSync @Inject constructor(
    private val groups: GroupRepo,
    private val index: RemoteIndex,
    private val remoteFiles: RemoteFileDao,
    private val files: FileDao,
    private val remote: RemoteDao,
    private val kv: KeyValueStore,
    private val meta: shop.fileboxbd.autobackup.data.index.MetaSync,
) {
    private val lock = Mutex()
    private val _running = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** True while the group is being read, for the small line on home. */
    val running: kotlinx.coroutines.flow.StateFlow<Boolean> = _running

    suspend fun lastSync(): Long? = kv.getLong(KEY_LAST)

    suspend fun sync(onCount: (Int) -> Unit = {}): SyncResult = lock.withLock {
        _running.value = true
        try { doSync(onCount) } finally { _running.value = false }
    }

    private suspend fun doSync(onCount: (Int) -> Unit): SyncResult =
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val items = index.scan(chatId, onCount)
            val now = System.currentTimeMillis()
            val grouped = items.groupBy { listOf(it.caption.kind, it.caption.sha256, it.caption.path, it.caption.deviceId) }
            var n = 0
            for ((_, parts) in grouped) {
                val first = parts.first().caption
                val ordered = parts.sortedBy { it.caption.part }.distinctBy { it.caption.part }
                n += upsert(first, chatId, ordered.map { it.messageId }, now)
            }
            runCatching { meta.pull(items.filter { it.caption.kind == "index" }, chatId) }
            val re = reconnect()
            kv.putLong(KEY_LAST, now)
            SyncResult(items.size, n, re)
        }

    /** Lists [cap]'s path too when its content is already in the group (the same photo in two folders). */
    suspend fun recordIfMissing(cap: Caption, chatId: Long, messageIds: List<Long>) {
        if (messageIds.isNotEmpty() && remoteFiles.atPath(cap.sha256, cap.path) == null && cap.kind != "index") record(cap, chatId, messageIds)
    }

    /** Puts a fresh upload into the Telegram folder its backup was set to. */
    suspend fun place(sha: String, path: String, folder: String) {
        if (folder.isEmpty()) return
        remoteFiles.atPath(sha, path)?.takeIf { it.folderId == null }?.let { remoteFiles.setFolder(listOf(it.id), folder) }
    }

    /** On a new phone the list must be known before anything is sent, or everything would go up twice. */
    suspend fun ensureKnown() { if (lastSync() == null) lock.withLock { if (lastSync() == null) { _running.value = true; try { doSync {} } finally { _running.value = false } } } }

    /** Message ids of this content if all of it is already in the group. */
    suspend fun messagesOf(sha: String): List<Long>? = remoteFiles.bySha(sha)?.takeIf { it.complete }?.ids()

    /** Called right after an upload so the files screen sees it without a full scan. */
    suspend fun record(cap: Caption, chatId: Long, messageIds: List<Long>) {
        upsert(cap.copy(part = 1), chatId, messageIds, System.currentTimeMillis())
    }

    private suspend fun upsert(cap: Caption, chatId: Long, ids: List<Long>, now: Long): Int {
        val row = RemoteFile(
            sha256 = cap.sha256, kind = cap.kind, deviceId = cap.deviceId, path = cap.path,
            size = cap.size, mtime = cap.mtime, chatId = chatId, messageIds = ids.joinToString(","),
            partTotal = cap.partTotal, seenAt = now,
        )
        val old = remoteFiles.find(cap.sha256, cap.path, cap.deviceId)
        return if (old == null) {
            remoteFiles.insert(row)
            1
        } else {
            remoteFiles.update(row.copy(id = old.id, star = old.star, folderId = old.folderId, trashedAt = old.trashedAt))
            0
        }
    }

    /** Local files whose SHA-256 is already in the group get their link back and count as safe. */
    private suspend fun reconnect(): Int {
        var n = 0
        val now = System.currentTimeMillis()
        for (sha in remoteFiles.ofKind("file").filter { it.complete }.map { it.sha256 }.distinct()) {
            val local = files.bySha(sha) ?: continue
            if (remote.ofFile(local.id).any { it.target == "tg_main" }) continue
            if (linkFromIndex(local.id, sha, now)) {
                files.update(local.copy(state = FileState.VERIFIED, lastSeen = now, attempts = 0, lastError = null))
                n++
            }
        }
        return n
    }

    /** Adds remote_copy rows for [fileId] from the index. Returns false when the index has no full copy. */
    suspend fun linkFromIndex(fileId: Long, sha: String, now: Long = System.currentTimeMillis()): Boolean {
        val r = remoteFiles.bySha(sha)?.takeIf { it.complete } ?: return false
        val ids = r.ids()
        remote.insertAll(
            ids.mapIndexed { i, id ->
                RemoteCopy(
                    fileId = fileId, sha256 = sha, target = "tg_main", chatId = r.chatId, messageId = id,
                    partNo = i + 1, partTotal = ids.size, remoteSize = 0, verifiedAt = now, verifyKind = "index",
                )
            },
        )
        return true
    }

    private companion object {
        const val KEY_LAST = "index_last_sync"
    }
}
