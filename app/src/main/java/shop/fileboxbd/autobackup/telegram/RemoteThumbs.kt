package shop.fileboxbd.autobackup.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.media.Thumbs
import javax.inject.Inject
import javax.inject.Singleton

/** Telegram's small preview of a document we sent, for files no longer on the phone. */
@Singleton
class RemoteThumbs @Inject constructor(private val td: TdClient) {
    suspend fun get(chatId: Long, messageId: Long, big: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        val key = "r:$chatId:$messageId"
        Thumbs.cached(key)?.let { return@withContext it }
        val doc = runCatching { (td.send(TdApi.GetMessage(chatId, messageId)).content as? TdApi.MessageDocument)?.document }.getOrNull()
            ?: return@withContext null
        val t = doc.thumbnail
        val b = if (t != null) {
            runCatching {
                val f = td.send(TdApi.DownloadFile(t.file.id, 1, 0, 0, true))
                BitmapFactory.decodeFile(f.local.path)
            }.getOrNull()
        } else null
        val out = b ?: if (!big) doc.minithumbnail?.data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } else null
        out?.also { Thumbs.put(key, it) }
    }
}
