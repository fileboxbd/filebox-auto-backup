package shop.fileboxbd.autobackup.data.index

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.FileSource
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.RemoteItem
import shop.fileboxbd.autobackup.telegram.TdClient
import shop.fileboxbd.autobackup.telegram.Uploader
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Folders, stars, the recycle bin and phone names, as one small file. Newest wins. */
data class MetaFile(val at: Long, val folders: List<CloudFolder>, val marks: List<Mark>, val phones: Map<String, String>) {
    data class Mark(val sha: String, val path: String, val star: Boolean, val folder: String?, val trashedAt: Long)

    fun toJson(): String = JSONObject().apply {
        put("v", 1); put("at", at)
        put("folders", JSONArray().apply {
            folders.forEach { put(JSONObject().put("id", it.id).put("n", it.name).put("c", it.color).put("p", it.pinned).put("t", it.createdAt)) }
        })
        put("marks", JSONArray().apply {
            marks.forEach { m -> put(JSONObject().put("h", m.sha).put("p", m.path).put("s", m.star).put("f", m.folder ?: "").put("t", m.trashedAt)) }
        })
        put("phones", JSONObject().apply { phones.forEach { (k, v) -> put(k, v) } })
    }.toString()

    companion object {
        fun parse(text: String): MetaFile {
            val o = JSONObject(text)
            val f = o.optJSONArray("folders") ?: JSONArray()
            val m = o.optJSONArray("marks") ?: JSONArray()
            val ph = o.optJSONObject("phones") ?: JSONObject()
            return MetaFile(
                o.getLong("at"),
                (0 until f.length()).map { f.getJSONObject(it) }.map { CloudFolder(it.getString("id"), it.getString("n"), it.optInt("c"), it.optBoolean("p"), it.optLong("t")) },
                (0 until m.length()).map { m.getJSONObject(it) }.map { Mark(it.getString("h"), it.getString("p"), it.optBoolean("s"), it.optString("f").ifEmpty { null }, it.optLong("t")) },
                ph.keys().asSequence().associateWith { ph.getString(it) },
            )
        }
    }
}

/** Keeps [MetaFile] in the group, so folders and the bin come back on a new phone too. */
@Singleton
class MetaSync @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val files: RemoteFileDao,
    private val folders: CloudFolderDao,
    private val groups: GroupRepo,
    private val uploader: Uploader,
    private val downloader: Downloader,
    private val td: TdClient,
    private val kv: KeyValueStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var waiting: Job? = null

    /** Call after any change; several changes close together are sent once. */
    fun changed() {
        waiting?.cancel()
        waiting = scope.launch {
            kv.putLong(KEY_DIRTY, 1)
            delay(4_000)
            runCatching { push() }
        }
    }

    /** Sends a change that did not get through before (no network, app closed). */
    suspend fun pushIfNeeded() {
        if (kv.getLong(KEY_DIRTY) == 1L || kv.getString(KEY_NAMED) != Build.MODEL) push()
    }

    suspend fun phones(): Map<String, String> = runCatching {
        val o = JSONObject(kv.getString(KEY_PHONES) ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private suspend fun savePhones(m: Map<String, String>) =
        kv.putString(KEY_PHONES, JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }.toString())

    private suspend fun push() = lock.withLock {
        withContext(Dispatchers.IO) {
            val dev = kv.getString("device_id") ?: return@withContext
            val chatId = groups.ensureGroup().chatId
            val phones = phones() + (dev to Build.MODEL)
            savePhones(phones)
            val now = System.currentTimeMillis()
            val meta = MetaFile(now, folders.all(), files.marked().map { MetaFile.Mark(it.sha256, it.path, it.star, it.folderId, it.trashedAt) }, phones)
            val f = File(ctx.cacheDir, "filebox-list.json").apply { writeText(meta.toJson()) }
            val old = kv.getString(KEY_MSG)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
            try {
                val r = uploader.upload(FileSource(f), PATH, "index", dev, chatId)
                kv.putString(KEY_MSG, r.parts.joinToString(",") { it.messageId.toString() })
                kv.putLong(KEY_AT, now)
                kv.putLong(KEY_DIRTY, 0)
                kv.putString(KEY_NAMED, Build.MODEL)
                if (old.isNotEmpty()) runCatching { td.send(TdApi.DeleteMessages(chatId, old.toLongArray(), true)) }
            } finally {
                f.delete()
            }
        }
    }

    /** [items] are the "index" messages found while reading the group. */
    suspend fun pull(items: List<RemoteItem>, chatId: Long) = lock.withLock {
        val newest = items.filter { it.caption.path == PATH }.maxByOrNull { it.messageId } ?: return@withLock
        withContext(Dispatchers.IO) {
            val out = File(ctx.cacheDir, "filebox-list-in.json")
            try {
                val r = downloader.download(chatId, listOf(newest.messageId), out)
                if (!r.matches) return@withContext
                val meta = MetaFile.parse(out.readText())
                savePhones(meta.phones + phones())
                if (kv.getLong(KEY_DIRTY) == 1L || meta.at <= (kv.getLong(KEY_AT) ?: 0)) return@withContext
                meta.folders.forEach { folders.put(it) }
                meta.marks.forEach { files.mark(it.sha, it.path, it.star, it.folder, it.trashedAt) }
                kv.putLong(KEY_AT, meta.at)
                kv.putString(KEY_MSG, newest.messageId.toString())
            } finally {
                out.delete()
            }
        }
    }

    private companion object {
        const val PATH = "meta/list.json"
        const val KEY_DIRTY = "meta_dirty"
        const val KEY_AT = "meta_at"
        const val KEY_MSG = "meta_msg"
        const val KEY_NAMED = "meta_phone_named"
        const val KEY_PHONES = "meta_phones"
    }
}
