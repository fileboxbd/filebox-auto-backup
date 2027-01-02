package shop.fileboxbd.autobackup.whatsapp

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.scan.Hasher
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.FileSource
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.RemoteIndex
import shop.fileboxbd.autobackup.telegram.TransferProgress
import shop.fileboxbd.autobackup.telegram.Uploader
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ManifestFile(val rel: String, val size: Long, val sha256: String, val messageIds: List<Long>)

data class Manifest(
    val id: String,
    val pkg: String,
    val takenAt: Long,
    val waBackupTime: Long,
    val cryptExt: String?,
    val state: String,
    val files: List<ManifestFile>,
) {
    val totalSize: Long get() = files.sumOf { it.size }
    val verified: Boolean get() = state == VERIFIED

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("pkg", pkg); put("takenAt", takenAt); put("waBackupTime", waBackupTime)
        put("cryptExt", cryptExt ?: ""); put("state", state)
        put("files", JSONArray().apply {
            files.forEach { f ->
                put(JSONObject().apply {
                    put("p", f.rel); put("s", f.size); put("h", f.sha256)
                    put("m", JSONArray().apply { f.messageIds.forEach { put(it) } })
                })
            }
        })
    }

    companion object {
        const val UPLOADED = "UPLOADED"
        const val VERIFIED = "VERIFIED"

        fun parse(o: JSONObject): Manifest {
            val arr = o.getJSONArray("files")
            val files = (0 until arr.length()).map { i ->
                val f = arr.getJSONObject(i)
                val m = f.getJSONArray("m")
                ManifestFile(f.getString("p"), f.getLong("s"), f.getString("h"), (0 until m.length()).map { m.getLong(it) })
            }
            return Manifest(
                o.getString("id"), o.getString("pkg"), o.getLong("takenAt"), o.optLong("waBackupTime"),
                o.optString("cryptExt").ifEmpty { null }, o.optString("state", UPLOADED), files,
            )
        }
    }
}

/** Chat snapshots, WhatsApp media and the restore helpers (section 8). Stage 2: plain and manual. */
@Singleton
class WaRepo @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val groups: GroupRepo,
    private val uploader: Uploader,
    private val downloader: Downloader,
    private val index: RemoteIndex,
    private val kv: KeyValueStore,
    private val list: shop.fileboxbd.autobackup.telegram.IndexSync,
    private val td: shop.fileboxbd.autobackup.telegram.TdClient,
) {
    private val base = File(ctx.filesDir, "wa")
    private val SAFE = "FileBox WhatsApp Safe"
    private val manifests = File(base, "snapshots")
    private val lock = Mutex()
    /** Apart from [lock]: a long run of photos must not hold up today's chat copy. */
    private val mediaLock = Mutex()
    private val maker = SnapshotMaker()

    // ---- local records ----

    fun snapshots(): List<Manifest> = (manifests.listFiles() ?: emptyArray())
        .filter { it.name.endsWith(".json") }
        .mapNotNull { runCatching { Manifest.parse(JSONObject(it.readText())) }.getOrNull() }
        .sortedByDescending { it.takenAt }

    private fun save(m: Manifest) {
        manifests.mkdirs()
        File(manifests, "${m.pkg}_${m.id}.json").writeText(m.toJson().toString())
    }

    private fun readMap(name: String): JSONObject {
        val f = File(base, name)
        return if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() } else JSONObject()
    }

    private fun writeMap(name: String, o: JSONObject) {
        base.mkdirs()
        val tmp = File(base, "$name.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(File(base, name))
    }

    private fun ids(a: JSONArray?): List<Long> = if (a == null) emptyList() else (0 until a.length()).map { a.getLong(it) }

    private fun mediaKey(app: WaApp, f: WaFile) = "${app.pkg}|${f.rel}|${f.size}|${f.mtime / 1000}"

    suspend fun deviceId(): String = kv.getString("device_id")
        ?: UUID.randomUUID().toString().take(8).also { kv.putString("device_id", it) }

    suspend fun savePhone(app: WaApp, phone: String) = kv.putString("wa_phone_${app.pkg}", phone)
    suspend fun phone(app: WaApp): String? = kv.getString("wa_phone_${app.pkg}")

    // ---- chat snapshot ----

    /** Makes a snapshot, uploads what is new (same SHA-256 is not sent twice), then its manifest. */
    suspend fun takeSnapshot(app: WaApp, root: File, onStatus: (String, Float?) -> Unit): Manifest = lock.withLock {
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val dev = deviceId()
            onStatus("চ্যাটের ফাইল স্থির হওয়ার অপেক্ষা (১ মিনিট)", null)
            val local = maker.make(app, root, File(ctx.cacheDir, "wa-snap")) { s ->
                if (s == "COPYING") onStatus("চ্যাটের ফাইল কপি হচ্ছে", null)
            }
            try {
                val uploaded = readMap("uploaded.json")
                val files = local.files.mapIndexed { i, f ->
                    val known = ids(uploaded.optJSONArray(f.sha256))
                    val msgIds = known.ifEmpty {
                        onStatus("তোলা হচ্ছে ${i + 1}/${local.files.size}: ${f.rel.substringAfterLast('/')}", null)
                        val r = uploader.upload(FileSource(File(local.dir, f.rel)), "${app.pkg}/${f.rel}", "wa_chat", dev, chatId) { p ->
                            if (p is TransferProgress.Sending) onStatus("তোলা হচ্ছে ${i + 1}/${local.files.size}", frac(p.done, p.total))
                        }
                        check(r.verified) { "size mismatch after upload" }
                        r.parts.map { it.messageId }.also { uploaded.put(f.sha256, JSONArray(it)); writeMap("uploaded.json", uploaded) }
                    }
                    ManifestFile(f.rel, f.size, f.sha256, msgIds)
                }
                val m = Manifest(local.id, app.pkg, local.takenAt, local.waBackupTime, local.cryptExt, Manifest.UPLOADED, files)
                val mf = File(local.dir.parentFile, "${local.id}.json").apply { writeText(m.toJson().toString()) }
                uploader.upload(FileSource(mf), "${app.pkg}/.snapshots/${local.id}.json", "wa_chat", dev, chatId)
                mf.delete()
                save(m)
                m
            } finally {
                local.dir.deleteRecursively()
            }
        }
    }

    /**
     * Deletes one chat copy from Telegram when the person asks (owner, 30 Dec). Files that other
     * copies still use are kept, so every other day can still be brought back.
     */
    suspend fun deleteSnapshot(m: Manifest) = lock.withLock {
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val others = snapshots().filter { !(it.pkg == m.pkg && it.id == m.id) }.flatMap { s -> s.files.map { it.sha256 } }.toSet()
            val uploaded = readMap("uploaded.json")
            val ids = ArrayList<Long>()
            for (f in m.files.distinctBy { it.sha256 }) {
                if (f.sha256 in others) continue
                ids += f.messageIds
                uploaded.remove(f.sha256)
            }
            // The copy's own list, sent as "<pkg>/.snapshots/<id>.json".
            val name = "${m.pkg}/.snapshots/${m.id}.json"
            runCatching {
                val found = td.send(org.drinkless.tdlib.TdApi.SearchChatMessages(chatId, null, "${m.id}.json", null, 0, 0, 20, org.drinkless.tdlib.TdApi.SearchMessagesFilterDocument()))
                found.messages.filter { msg ->
                    (msg.content as? org.drinkless.tdlib.TdApi.MessageDocument)?.caption?.text
                        ?.let { shop.fileboxbd.autobackup.core.caption.Caption.parse(it)?.path } == name
                }.forEach { ids += it.id }
            }
            for (chunk in ids.distinct().chunked(100)) {
                td.send(org.drinkless.tdlib.TdApi.DeleteMessages(chatId, chunk.toLongArray(), true))
            }
            writeMap("uploaded.json", uploaded)
            File(manifests, "${m.pkg}_${m.id}.json").delete()
        }
    }

    /** Downloads every file of a snapshot again and compares SHA-256 (section 6: only then VERIFIED). */
    suspend fun verify(m: Manifest, onStatus: (String, Float?) -> Unit): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val tmp = File(ctx.cacheDir, "wa-verify").apply { mkdirs() }
            var ok = true
            for ((i, f) in m.files.distinctBy { it.sha256 }.withIndex()) {
                val out = File(tmp, f.sha256)
                try {
                    val r = downloader.download(chatId, f.messageIds, out) { p ->
                        if (p is TransferProgress.Receiving) onStatus("যাচাই ${i + 1}/${m.files.size}", frac(p.done, p.total))
                    }
                    if (r.sha256 != f.sha256) ok = false
                } finally {
                    out.delete()
                }
            }
            if (ok) save(m.copy(state = Manifest.VERIFIED))
            ok
        }
    }

    // ---- media ----

    /** How many WhatsApp photos, videos and voice notes are already up. */
    fun mediaCount(): Int = readMap("media.json").length()

    fun pendingMedia(app: WaApp, root: File): List<WaFile> {
        val reg = readMap("media.json")
        return WaLayout.mediaFiles(root).filter { !reg.has(mediaKey(app, it)) }
    }

    /** Once: media sent by older versions is added to the list people see. */
    private suspend fun repairMediaList(reg: JSONObject, chatId: Long, dev: String) {
        if (kv.getLong("wa_list_repaired_v1") != null) return
        for (k in reg.keys()) {
            val p = k.split("|")
            if (p.size < 4) continue
            val o = reg.getJSONObject(k)
            val m = ids(o.optJSONArray("m"))
            list.recordIfMissing(
                shop.fileboxbd.autobackup.core.caption.Caption("wa_media", dev, "${p[0]}/${p[1]}", p[2].toLongOrNull() ?: 0, p[3].toLongOrNull() ?: 0, o.optString("h"), 1, maxOf(1, m.size)),
                chatId, m,
            )
        }
        kv.putLong("wa_list_repaired_v1", 1)
    }

    /** Uploads WhatsApp media that is not up yet, folder structure kept (section 8.5). */
    suspend fun uploadMedia(
        app: WaApp,
        root: File,
        allow: suspend (Long) -> Boolean = { true },
        used: suspend (Long) -> Unit = {},
        deadline: Long = Long.MAX_VALUE,
        onStatus: (String, Float?) -> Unit,
    ): Int = mediaLock.withLock {
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val dev = deviceId()
            val reg = readMap("media.json")
            val todo = WaLayout.mediaFiles(root).filter { !reg.has(mediaKey(app, it)) }
            list.ensureKnown()
            repairMediaList(reg, chatId, dev)
            for ((i, f) in todo.withIndex()) {
                if (System.currentTimeMillis() > deadline || shop.fileboxbd.autobackup.engine.Progress.paused.value) break
                onStatus("মিডিয়া তোলা হচ্ছে ${i + 1}/${todo.size}", null)
                val file = File(root, f.rel)
                if (!file.exists()) continue
                // Sent before, from an earlier phone or another folder: only noted, not sent again.
                val sha = runCatching { shop.fileboxbd.autobackup.scan.Hasher.sha256(file) }.getOrNull() ?: continue
                val there = list.messagesOf(sha)
                if (there != null) {
                    list.recordIfMissing(shop.fileboxbd.autobackup.core.caption.Caption("wa_media", dev, "${app.pkg}/${f.rel}", file.length(), file.lastModified() / 1000, sha, 1, there.size), chatId, there)
                    reg.put(mediaKey(app, f), JSONObject().put("h", sha).put("m", JSONArray(there)))
                    writeMap("media.json", reg)
                    continue
                }
                if (!allow(file.length())) continue // over today's mobile data limit
                // One bad file must not stop the ones after it; it stays in the list for next time.
                val r = try { uploader.upload(FileSource(file), "${app.pkg}/${f.rel}", "wa_media", dev, chatId) { p ->
                    if (p is shop.fileboxbd.autobackup.telegram.TransferProgress.Sending && p.total > 0) {
                        shop.fileboxbd.autobackup.engine.Progress.show(
                            shop.fileboxbd.autobackup.engine.LiveTransfer(file.name, file.length(), p.done.toFloat() / p.total, file.path, "wa_media"),
                        )
                    }
                } } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: shop.fileboxbd.autobackup.telegram.TdException) {
                    if (e.code == 401 || e.retryAfter != null) throw e
                    continue
                } catch (e: Exception) {
                    continue
                } finally {
                    shop.fileboxbd.autobackup.engine.Progress.show(null)
                }
                used(file.length())
                if (!r.verified) continue
                runCatching {
                    list.record(
                        shop.fileboxbd.autobackup.core.caption.Caption("wa_media", dev, "${app.pkg}/${f.rel}", r.size, file.lastModified() / 1000, r.sha256, 1, r.parts.size),
                        chatId, r.parts.sortedBy { it.partNo }.map { it.messageId },
                    )
                }
                reg.put(mediaKey(app, f), JSONObject().put("h", r.sha256).put("m", JSONArray(r.parts.map { it.messageId })))
                writeMap("media.json", reg)
            }
            todo.size
        }
    }

    // ---- new phone: read everything back from captions ----

    suspend fun syncFromTelegram(onStatus: (String, Float?) -> Unit): Int = lock.withLock { mediaLock.withLock {
        withContext(Dispatchers.IO) {
            val chatId = groups.ensureGroup().chatId
            val items = index.scan(chatId) { n -> onStatus("Telegram-এর তালিকা পড়া হচ্ছে ($n)", null) }
            val uploaded = readMap("uploaded.json")
            val media = readMap("media.json")
            val known = snapshots().map { "${it.pkg}_${it.id}" }.toSet()
            // Group parts of the same file by SHA-256, in part order.
            val bySha = items.groupBy { it.caption.sha256 to it.caption.kind }
            for ((key, parts) in bySha) {
                val (sha, kind) = key
                val sorted = parts.sortedBy { it.caption.part }
                val first = sorted.first().caption
                if (sorted.size != first.partTotal) continue // incomplete upload
                val msgIds = sorted.map { it.messageId }
                when (kind) {
                    "wa_chat" -> if ("/.snapshots/" in first.path) {
                        val pkg = first.path.substringBefore('/')
                        val id = first.path.substringAfterLast('/').removeSuffix(".json")
                        if ("${pkg}_$id" !in known) {
                            val out = File(ctx.cacheDir, "manifest-$id.json")
                            try {
                                val r = downloader.download(chatId, msgIds, out)
                                if (r.matches) save(Manifest.parse(JSONObject(out.readText())))
                            } finally {
                                out.delete()
                            }
                        }
                    } else if (!uploaded.has(sha)) {
                        uploaded.put(sha, JSONArray(msgIds))
                    }
                    "wa_media" -> {
                        val pkg = first.path.substringBefore('/')
                        val rel = first.path.substringAfter('/')
                        media.put("$pkg|$rel|${first.size}|${first.mtime}", JSONObject().put("h", sha).put("m", JSONArray(msgIds)))
                    }
                }
            }
            writeMap("uploaded.json", uploaded)
            writeMap("media.json", media)
            snapshots().size
        }
    } }

    // ---- restore steps (section 8.7) ----

    fun stagingDir(m: Manifest) = File(ctx.filesDir, "wa-restore/${m.pkg}_${m.id}")

    /** Step 2: the whole set of the chosen day, every SHA-256 checked. */
    suspend fun downloadSnapshot(m: Manifest, onStatus: (String, Float?) -> Unit) = withContext(Dispatchers.IO) {
        val chatId = groups.ensureGroup().chatId
        val dir = stagingDir(m).apply { mkdirs() }
        for ((i, f) in m.files.withIndex()) {
            val out = File(dir, f.rel)
            if (out.exists() && out.length() == f.size && Hasher.sha256(out) == f.sha256) continue
            val r = downloader.download(chatId, f.messageIds, out) { p ->
                if (p is TransferProgress.Receiving) onStatus("নামানো হচ্ছে ${i + 1}/${m.files.size}", frac(p.done, p.total))
            }
            check(r.sha256 == f.sha256) { "SHA-256 mismatch for ${f.rel}" }
        }
    }

    /** Step 4: old Databases/ is moved aside, never deleted; every file checked again after writing. */
    suspend fun placeFiles(m: Manifest, target: File, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val dir = stagingDir(m)
        target.mkdirs()
        for (top in listOf(WaLayout.DATABASES, WaLayout.BACKUPS)) {
            val old = File(target, top)
            if (old.exists()) {
                val aside = File(target, "$top.before-$now")
                check(old.renameTo(aside)) { "could not move old $top aside" }
            }
        }
        for (f in m.files) {
            val src = File(dir, f.rel)
            val dst = File(target, f.rel)
            dst.parentFile?.mkdirs()
            src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
            check(Hasher.sha256(dst) == f.sha256) { "file changed while writing: ${f.rel}" }
        }
        // Guard against WhatsApp/WhatsApp/Databases style mistakes.
        check(File(target, WaLayout.DATABASES).isDirectory) { "Databases folder missing" }
    }

    /**
     * Uninstalling WhatsApp also deletes its photos on the phone. Before that its whole folder is
     * moved to a safe place on the same phone (a rename, so instant and without extra space).
     */
    fun setAside(app: WaApp, storage: File): Boolean {
        val safe = safeDir(app, storage)
        var ok = true
        for ((key, root) in listOf("new" to app.newRoot(storage), "old" to app.oldRoot(storage))) {
            if (!root.isDirectory) continue
            val to = File(safe, "$key/${root.name}")
            to.parentFile?.mkdirs()
            if (to.exists()) moveInto(root, to) else if (!root.renameTo(to)) ok = false
        }
        if (safe.isDirectory) runCatching { File(safe, ".nomedia").createNewFile() }
        if (!ok) putBack(app, storage)
        return ok
    }

    /** The person changed their mind: everything returns to where it was. */
    fun putBack(app: WaApp, storage: File) {
        val safe = safeDir(app, storage)
        for ((key, root) in listOf("new" to app.newRoot(storage), "old" to app.oldRoot(storage))) {
            val from = File(safe, "$key/${root.name}")
            if (!from.isDirectory) continue
            root.parentFile?.mkdirs()
            if (!root.exists() && from.renameTo(root)) continue
            moveInto(from, root)
        }
        safe.deleteRecursivelyIfEmpty()
    }

    /** After the chat files are placed: photos, videos and voice go back beside them. */
    fun mediaBack(app: WaApp, storage: File, target: File): Int {
        var n = 0
        for (key in listOf("new", "old")) for (root in File(safeDir(app, storage), key).listFiles().orEmpty()) {
            val media = File(root, WaLayout.MEDIA)
            if (!media.isDirectory) continue
            val to = File(target, WaLayout.MEDIA)
            n += media.walkTopDown().count { it.isFile }
            if (!to.exists() && media.renameTo(to)) continue
            moveInto(media, to)
        }
        return n
    }

    /** Old chat files that were set aside go only when a copy of them is in Telegram. */
    fun dropAside(app: WaApp, storage: File) {
        safeDir(app, storage).deleteRecursively()
        File(storage, SAFE).let { if (it.listFiles()?.all { f -> f.name == ".nomedia" } != false) it.deleteRecursively() }
    }

    fun hasAside(app: WaApp, storage: File) = safeDir(app, storage).walkTopDown().any { it.isFile && it.name != ".nomedia" }

    private fun safeDir(app: WaApp, storage: File) = File(storage, "$SAFE/${app.pkg}")

    private fun File.deleteRecursivelyIfEmpty() {
        if (walkTopDown().none { it.isFile && it.name != ".nomedia" }) deleteRecursively()
    }

    /** Moves files one by one; one that is already there is never written over. */
    private fun moveInto(from: File, to: File) {
        from.walkTopDown().filter { it.isFile }.toList().forEach { f ->
            val dst = File(to, f.relativeTo(from).path)
            if (dst.exists()) return@forEach
            dst.parentFile?.mkdirs()
            if (!f.renameTo(dst)) {
                val at = f.lastModified()
                f.copyTo(dst)
                dst.setLastModified(at)
                if (dst.length() == f.length()) f.delete()
            }
        }
    }

    /** Step 7: only what is missing comes back; existing files are never overwritten. */
    suspend fun restoreMissingMedia(app: WaApp, target: File, onStatus: (String, Float?) -> Unit): Int = withContext(Dispatchers.IO) {
        val chatId = groups.ensureGroup().chatId
        val reg = readMap("media.json")
        val todo = reg.keys().asSequence().filter { it.startsWith(app.pkg + "|") }.toList()
        var restored = 0
        for ((i, k) in todo.withIndex()) {
            val parts = k.split("|")
            if (parts.size < 4) continue
            val dst = File(target, parts[1])
            if (dst.exists()) continue
            onStatus("মিডিয়া ফেরত আসছে ${i + 1}/${todo.size}", null)
            val o = reg.getJSONObject(k)
            // One that is gone from Telegram must not stop the rest.
            val r = try {
                downloader.download(chatId, ids(o.optJSONArray("m")), dst)
            } catch (e: kotlinx.coroutines.CancellationException) {
                dst.delete()
                throw e
            } catch (e: shop.fileboxbd.autobackup.telegram.NoSpaceException) {
                dst.delete()
                throw e
            } catch (e: Exception) {
                dst.delete()
                continue
            }
            if (r.sha256 == o.optString("h")) {
                parts[3].toLongOrNull()?.let { dst.setLastModified(it * 1000) }
                restored++
            } else {
                dst.delete()
            }
        }
        restored
    }

    fun cleanup(m: Manifest) {
        stagingDir(m).deleteRecursively()
    }

    private fun frac(done: Long, total: Long) = if (total <= 0) null else (done.toFloat() / total).coerceIn(0f, 1f)
}
