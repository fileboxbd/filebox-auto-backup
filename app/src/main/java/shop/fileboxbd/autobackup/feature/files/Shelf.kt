package shop.fileboxbd.autobackup.feature.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import shop.fileboxbd.autobackup.core.caption.Caption
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.telegram.TransferProgress
import shop.fileboxbd.autobackup.telegram.UploadSource
import shop.fileboxbd.autobackup.telegram.Uploader
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.data.Library
import shop.fileboxbd.autobackup.data.index.CloudFolder
import shop.fileboxbd.autobackup.data.index.CloudFolderDao
import shop.fileboxbd.autobackup.data.index.MetaSync
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.restore.Bin
import shop.fileboxbd.autobackup.restore.FileActions
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What can be done with files, the same on every page: choose, download, share, zip, star,
 * move to a folder, delete. Also remembers which list a file was opened from, for swiping.
 */
@Singleton
class Shelf @Inject constructor(
    val lib: Library,
    val actions: FileActions,
    private val files: RemoteFileDao,
    private val folderDao: CloudFolderDao,
    private val meta: MetaSync,
    private val bin: Bin,
    @ApplicationContext private val ctx: Context,
    private val uploader: Uploader,
    private val groups: GroupRepo,
    private val index: IndexSync,
    private val kv: KeyValueStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val folders = folderDao.watch().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val chosen = mutableStateListOf<Item>()
    val choosing: Boolean get() = chosen.isNotEmpty()

    /** The list and place a picture was opened from. */
    var open: List<Item> = emptyList(); private set
    var at: Int = 0

    /** A line over the menu: what is being done, or what was done. */
    var doing by mutableStateOf<String?>(null); private set
    var part by mutableStateOf<Float?>(null); private set
    var said by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun show(list: List<Item>, i: Item) {
        open = list
        at = list.indexOfFirst { it.key == i.key }.coerceAtLeast(0)
    }

    fun flip(i: Item) {
        val k = chosen.indexOfFirst { it.key == i.key }
        if (k >= 0) chosen.removeAt(k) else chosen.add(i)
    }

    fun isChosen(i: Item) = chosen.any { it.key == i.key }
    fun clear() = chosen.clear()

    private fun work(what: String, block: suspend () -> String) {
        if (doing != null) { said = "আগের কাজটা শেষ হতে দিন।"; return }
        doing = what
        said = null
        job = scope.launch {
            try {
                said = block()
            } catch (e: CancellationException) {
                said = "কাজটা থামানো হয়েছে।"
            } catch (e: Exception) {
                said = "কাজটা শেষ হয়নি। নেট আর ফোনের জায়গা দেখে আবার চেষ্টা করুন।"
            } finally {
                doing = null
                part = null
            }
        }
    }

    fun stop() { job?.cancel() }

    private fun n(l: List<Item>) = BanglaFormat.count(l.size.toLong())

    fun download(l: List<Item>) {
        val list = l.toList()
        clear()
        work("${n(list)} ফাইল নামছে") {
            list.forEachIndexed { k, i -> actions.download(i) { p -> part = (k + p) / list.size } }
            "${n(list)} ফাইল নেমেছে, Download > FileBox Restore ফোল্ডারে।"
        }
    }

    fun share(l: List<Item>) {
        val list = l.toList()
        clear()
        work("ফাইল তৈরি হচ্ছে") {
            val f = list.mapIndexed { k, i -> actions.get(i) { p -> part = (k + p) / list.size } }
            if (actions.share(f)) "" else "শেয়ার করার মতো অ্যাপ পাওয়া যায়নি।"
        }
    }

    fun zip(l: List<Item>, name: String) {
        val list = l.toList()
        clear()
        work("ZIP বানানো হচ্ছে") {
            val f = actions.zip(list, name) { part = it }
            "${f.name} তৈরি, Download > FileBox Restore ফোল্ডারে।"
        }
    }

    /** Files the person picked by hand, from any app that gives files. */
    fun upload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        work("${BanglaFormat.count(uris.size.toLong())} ফাইল উঠছে") {
            var ok = 0
            withContext(Dispatchers.IO) {
                val dev = kv.getString("device_id") ?: "phone"
                val chat = groups.ensureGroup().chatId
                uris.forEachIndexed { n, u ->
                    try {
                        val src = PickedSource(ctx, u)
                        val path = "Uploads/" + src.name
                        val r = uploader.upload(src, path, "file", dev, chat) { p ->
                            if (p is TransferProgress.Sending && p.total > 0) part = (n + ((p.part - 1) + p.done.toFloat() / p.total) / p.parts) / uris.size
                        }
                        if (r.verified) {
                            index.record(Caption("file", dev, path, r.size, src.mtime, r.sha256, 1, r.parts.size), chat, r.parts.sortedBy { it.partNo }.map { it.messageId })
                            ok++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The others still go up; the count tells how many did.
                    }
                }
            }
            if (ok == uris.size) "${BanglaFormat.count(ok.toLong())} ফাইল উঠেছে।" else "${BanglaFormat.count((uris.size - ok).toLong())} ফাইল তোলা শেষ হয়নি। আবার চেষ্টা করুন।"
        }
    }

    fun star(l: List<Item>, on: Boolean) {
        val ids = l.mapNotNull { it.remote?.id }
        clear()
        scope.launch { files.setStar(ids, on); meta.changed() }
    }

    fun move(l: List<Item>, to: CloudFolder?) {
        val ids = l.mapNotNull { it.remote?.id }
        clear()
        scope.launch {
            files.setFolder(ids, to?.id)
            meta.changed()
            said = if (to == null) "ফোল্ডার থেকে সরানো হয়েছে।" else "\"${to.name}\" ফোল্ডারে রাখা হয়েছে।"
        }
    }

    fun delete(l: List<Item>) {
        val list = l.mapNotNull { it.remote }
        clear()
        scope.launch {
            bin.put(list)
            said = "${BanglaFormat.count(list.size.toLong())} ফাইল রিসাইকেল বিনে গেছে। ৩০ দিন পর্যন্ত ফেরত আনা যাবে।"
        }
    }

    fun makeFolder(name: String, color: Int, pinned: Boolean, put: List<Item> = emptyList()): CloudFolder {
        val f = CloudFolder(UUID.randomUUID().toString().take(12), name.trim(), color, pinned, System.currentTimeMillis())
        scope.launch {
            folderDao.put(f)
            if (put.isNotEmpty()) files.setFolder(put.mapNotNull { it.remote?.id }, f.id)
            meta.changed()
        }
        return f
    }

    fun changeFolder(f: CloudFolder) = scope.launch { folderDao.put(f); meta.changed() }.let { }

    /** The files stay; only the folder goes. */
    fun removeFolder(f: CloudFolder) = scope.launch { files.emptyFolder(f.id); folderDao.delete(f.id); meta.changed() }.let { }
}

/** A file from the system picker. Its bytes are copied to the cache part by part while going up. */
private class PickedSource(private val ctx: Context, private val uri: Uri) : UploadSource {
    override val name: String
    override val size: Long
    override val mtime: Long = System.currentTimeMillis() / 1000
    override val localPath: String? = null

    init {
        var n: String? = null
        var s = -1L
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) { n = it.getString(0); if (!it.isNull(1)) s = it.getLong(1) }
        }
        name = (n ?: uri.lastPathSegment ?: "file").replace('/', '_')
        size = if (s >= 0) s else open().use { i -> val b = ByteArray(1 shl 16); var t = 0L; while (true) { val k = i.read(b); if (k < 0) break; t += k }; t }
    }

    override fun open() = ctx.contentResolver.openInputStream(uri) ?: error("closed")
}
