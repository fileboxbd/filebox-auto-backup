package shop.fileboxbd.autobackup.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The picture of a document in the group, for files no longer on the phone. First Telegram's own
 * small preview; files sent before previews existed have none, so then the photo itself is fetched
 * (up to 10 MB) when [allowFull] is true, shrunk, and Telegram's cached copy is removed again.
 */
@Singleton
class RemoteThumbs @Inject constructor(private val td: TdClient) {
    private val gate = Semaphore(3)
    private val failed = ConcurrentHashMap.newKeySet<String>()

    suspend fun get(chatId: Long, messageId: Long, name: String, allowFull: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        val key = "r:$chatId:$messageId"
        Thumbs.cached(key)?.let { return@withContext it }
        if (!allowFull && key in failed) return@withContext null
        gate.withPermit {
            val doc = runCatching { (td.send(TdApi.GetMessage(chatId, messageId)).content as? TdApi.MessageDocument)?.document }.getOrNull()
                ?: return@withPermit null
            val t = doc.thumbnail
            var b: Bitmap? = if (t != null) {
                runCatching { BitmapFactory.decodeFile(td.send(TdApi.DownloadFile(t.file.id, 1, 0, 0, true)).local.path) }.getOrNull()
            } else null
            if (b == null && allowFull && mediaTypeOf(name) == MediaType.PHOTO) {
                val f = doc.document
                val size = if (f.size > 0) f.size else f.expectedSize
                if (size in 1..MAX_FULL) {
                    val already = f.local.isDownloadingCompleted
                    b = runCatching {
                        val got = td.send(TdApi.DownloadFile(f.id, 1, 0, 0, true))
                        Thumbs.decodeSampled(got.local.path, 400)
                    }.getOrNull()
                    if (!already) runCatching { td.send(TdApi.DeleteFile(f.id)) }
                }
            }
            if (b == null) b = doc.minithumbnail?.data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            if (b == null) failed += key
            b?.also { Thumbs.put(key, it) }
        }
    }

    private companion object {
        const val MAX_FULL = 10L * 1024 * 1024
    }
}
