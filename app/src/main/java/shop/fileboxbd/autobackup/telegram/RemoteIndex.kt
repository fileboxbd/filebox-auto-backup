package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.caption.Caption
import javax.inject.Inject
import javax.inject.Singleton

data class RemoteItem(val messageId: Long, val caption: Caption, val remoteSize: Long)

/**
 * Rebuilds the file list from captions alone (section 6), so nothing depends on
 * a local database surviving.
 */
@Singleton
class RemoteIndex @Inject constructor(private val td: TdClient) {
    suspend fun scan(chatId: Long, onCount: (Int) -> Unit = {}): List<RemoteItem> {
        val out = ArrayList<RemoteItem>()
        var from = 0L
        while (true) {
            val page = td.send(
                TdApi.SearchChatMessages(chatId, null, "", null, from, 0, 100, TdApi.SearchMessagesFilterDocument()),
            )
            for (m in page.messages) {
                val cap = m.captionText()?.let { Caption.parse(it) } ?: continue
                val f = m.documentFile() ?: continue
                out += RemoteItem(m.id, cap, if (f.size > 0) f.size else f.expectedSize)
            }
            onCount(out.size)
            if (page.nextFromMessageId == 0L || page.messages.isEmpty()) break
            from = page.nextFromMessageId
        }
        return out
    }
}
