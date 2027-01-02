package shop.fileboxbd.autobackup.data

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.PhoneFile
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.telegram.RemoteThumbs
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** One thing to look at: in Telegram ([remote]), or on the phone and still waiting ([phone]). */
data class Item(
    val key: String,
    val path: String,
    val size: Long,
    /** Milliseconds. */
    val time: Long,
    val remote: RemoteFile?,
    val phone: PhoneFile?,
) {
    val name: String get() = path.substringAfterLast('/')
    val type: MediaType by lazy(LazyThreadSafetyMode.NONE) { mediaTypeOf(path) }
    val source: Source by lazy(LazyThreadSafetyMode.NONE) { sourceOfPath(path) }
    val waiting: Boolean get() = remote == null
    val isPicture: Boolean get() = type == MediaType.PHOTO || type == MediaType.VIDEO
}

fun RemoteFile.toItem() = Item("r$id", path, size, mtime * 1000, this, null)

data class TypeTotal(val files: Int, val bytes: Long)

/** The list behind home, gallery, files and folders. Read once, shared by all pages. */
@Singleton
class Library @Inject constructor(
    dao: RemoteFileDao,
    local: FileDao,
    private val thumbs: RemoteThumbs,
    private val device: WaDevice,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** While files go up the table changes all the time; once a second is plenty for the eye. */
    private fun <T> Flow<T>.calm(): Flow<T> = conflate().onEach { delay(900) }

    val remote = dao.watchAll().map { l -> l.distinctBy { it.sha256 + it.path }.map { it.toItem() } }.calm().flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private val waiting = local.watchWaiting(3000).map { l ->
        val root = device.storage.path + "/"
        l.map { Item("p${it.id}", it.file.path.removePrefix(root), it.size, it.mtime, null, it) }
    }.calm().flowOn(Dispatchers.Default)

    /** In Telegram or still on the way, newest first. */
    val all = combine(remote, waiting) { r, w -> if (r == null) null else (r + w).sortedByDescending { it.time } }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val types = remote.map { l -> l.orEmpty().groupBy { it.type }.mapValues { (_, v) -> TypeTotal(v.size, v.sumOf { it.size }) } }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The file on this phone at the same place, even if it changed a little. */
    fun onPhone(r: RemoteFile): File? {
        val f = if (r.kind == "wa_media") {
            val app = WaApp.of(r.path.substringBefore('/')) ?: return null
            val rel = r.path.substringAfter('/')
            WaLayout.mediaRoots(app, device.storage).map { File(it, rel) }.firstOrNull { it.isFile } ?: return null
        } else {
            File(device.storage, r.path)
        }
        return f.takeIf { it.isFile }
    }

    fun fileOf(i: Item): File? = i.phone?.file?.takeIf { it.isFile } ?: i.remote?.let { onPhone(it) }

    /** Only when it is exactly what was backed up. */
    fun sameFile(i: Item): File? = fileOf(i)?.takeIf { it.length() == i.size }

    /** On a grid the photo itself is fetched only on Wi-Fi; opened large always. */
    suspend fun thumb(i: Item, big: Boolean = false): Bitmap? =
        fileOf(i)?.let { Thumbs.local(it) }
            ?: i.remote?.let { r -> r.ids().firstOrNull()?.let { thumbs.get(r.chatId, it, r.path, allowFull = big || !device.onMeteredNetwork()) } }
}
