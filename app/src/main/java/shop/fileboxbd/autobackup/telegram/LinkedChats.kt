package shop.fileboxbd.autobackup.telegram

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class LinkedChat(val id: Long, val title: String, val channel: Boolean, val files: Int)
data class ChatFile(val chatId: Long, val messageId: Long, val name: String, val size: Long, val time: Long, val fileId: Int)

/** Files of the person's own groups and channels, to look at and download only. Nothing there is changed. */
@Singleton
class LinkedChats @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val td: TdClient,
    private val kv: KeyValueStore,
    private val groups: GroupRepo,
) {
    suspend fun linked(): Set<Long> = kv.getString(KEY)?.split(',')?.mapNotNull { it.toLongOrNull() }?.toSet().orEmpty()

    suspend fun link(id: Long, on: Boolean) {
        val s = linked().let { if (on) it + id else it - id }
        kv.putString(KEY, s.joinToString(","))
    }

    /** Groups and channels, newest talk first. File counts come with [count]. */
    suspend fun chats(): List<LinkedChat> = withContext(Dispatchers.IO) {
        try {
            td.send(TdApi.LoadChats(TdApi.ChatListMain(), 200))
        } catch (e: TdException) {
            if (e.code != 404) throw e
        }
        val own = groups.savedChatId()
        val ids = td.send(TdApi.GetChats(TdApi.ChatListMain(), 200)).chatIds.toList()
        ids.filter { it != own }.mapNotNull { id ->
            val c = runCatching { td.send(TdApi.GetChat(id)) }.getOrNull() ?: return@mapNotNull null
            when (val t = c.type) {
                is TdApi.ChatTypeSupergroup -> LinkedChat(id, c.title, t.isChannel, -1)
                is TdApi.ChatTypeBasicGroup -> LinkedChat(id, c.title, false, -1)
                else -> null
            }
        }
    }

    private val kinds = listOf(TdApi.SearchMessagesFilterDocument(), TdApi.SearchMessagesFilterVideo(), TdApi.SearchMessagesFilterPhoto(), TdApi.SearchMessagesFilterAudio())

    suspend fun count(id: Long): Int = coroutineScope {
        kinds.map { f -> async { runCatching { td.send(TdApi.SearchChatMessages(id, null, "", null, 0, 0, 1, f)).totalCount }.getOrDefault(0) } }.awaitAll().sum()
    }

    /** One page of each kind, older ones with [before] (message ids already shown). */
    suspend fun files(chatId: Long, kind: Int, from: Long): Pair<List<ChatFile>, Long> = withContext(Dispatchers.IO) {
        val page = td.send(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, 60, kinds[kind]))
        page.messages.mapNotNull { m -> describe(m) } to page.nextFromMessageId
    }

    private fun describe(m: TdApi.Message): ChatFile? {
        val t = m.date * 1000L
        return when (val x = m.content) {
            is TdApi.MessageDocument -> ChatFile(m.chatId, m.id, x.document.fileName.ifEmpty { "file" }, size(x.document.document), t, x.document.document.id)
            is TdApi.MessageVideo -> ChatFile(m.chatId, m.id, x.video.fileName.ifEmpty { "video_${m.date}.mp4" }, size(x.video.video), t, x.video.video.id)
            is TdApi.MessageAudio -> ChatFile(m.chatId, m.id, x.audio.fileName.ifEmpty { "audio_${m.date}.mp3" }, size(x.audio.audio), t, x.audio.audio.id)
            is TdApi.MessagePhoto -> x.photo.sizes.maxByOrNull { it.width }?.let { ChatFile(m.chatId, m.id, "photo_${m.date}.jpg", size(it.photo), t, it.photo.id) }
            else -> null
        }
    }

    private fun size(f: TdApi.File) = if (f.size > 0) f.size else f.expectedSize

    /** Into Download/FileBox Restore. */
    suspend fun download(f: ChatFile): File = withContext(Dispatchers.IO) {
        val got = td.send(TdApi.DownloadFile(f.fileId, 32, 0, 0, true))
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FileBox Restore").apply { mkdirs() }
        val out = freeName(dir, f.name)
        File(got.local.path).copyTo(out)
        runCatching { td.send(TdApi.DeleteFile(f.fileId)) }
        MediaScannerConnection.scanFile(ctx, arrayOf(out.path), null, null)
        out
    }

    private companion object {
        const val KEY = "linked_chats"
    }
}

/** A name that is not taken yet: "a.pdf", "a (1).pdf". Odd characters become "_". */
fun freeName(dir: File, name: String): File {
    val clean = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trimStart('.').ifEmpty { "file" }
    var out = File(dir, clean)
    var k = 1
    val ext = clean.substringAfterLast('.', "")
    while (out.exists()) {
        out = File(dir, if (ext.isEmpty()) "$clean ($k)" else clean.substringBeforeLast('.') + " ($k).$ext")
        k++
    }
    return out
}
