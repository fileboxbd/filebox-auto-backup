package shop.fileboxbd.autobackup.telegram

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import java.io.IOException

/**
 * Plays a video or sound straight from the group, without downloading it first: TDLib is asked for
 * the bytes around the play head and they are read as they arrive.
 * Uri: fbtg://<chatId>/<id,id,...> (a big file sits in several parts).
 */
@OptIn(UnstableApi::class)
class TdStream(private val td: TdClient) : BaseDataSource(true) {
    private class Part(val id: Int, val size: Long)

    private var uri: Uri? = null
    private var parts: List<Part> = emptyList()
    private var position = 0L
    private var left = 0L
    private var opened = false
    private var asked = -1L

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        uri = spec.uri
        val chat = spec.uri.host!!.toLong()
        val ids = spec.uri.lastPathSegment!!.split(',').map { it.toLong() }
        try {
            if (parts.isEmpty()) parts = runBlocking {
                ids.map { id ->
                    val f = td.send(TdApi.GetMessage(chat, id)).documentFile() ?: throw IOException("no document")
                    Part(f.id, if (f.size > 0) f.size else f.expectedSize)
                }
            }
        } catch (e: TdException) {
            throw IOException(e)
        }
        val total = parts.sumOf { it.size }
        position = spec.position
        if (position > total) throw IOException("past the end")
        left = if (spec.length != C.LENGTH_UNSET.toLong()) minOf(spec.length, total - position) else total - position
        asked = -1
        opened = true
        transferStarted(spec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left <= 0) return C.RESULT_END_OF_INPUT
        var start = position
        var at = 0
        while (at < parts.lastIndex && start >= parts[at].size) { start -= parts[at].size; at++ }
        val p = parts[at]
        val want = minOf(length.toLong(), left, p.size - start, CHUNK).toInt()
        val data = try { runBlocking { fetch(p, start, want) } } catch (e: TdException) { throw IOException(e) }
        if (data.isEmpty()) throw IOException("no data")
        System.arraycopy(data, 0, buffer, offset, data.size)
        position += data.size
        left -= data.size
        bytesTransferred(data.size)
        return data.size
    }

    private suspend fun fetch(p: Part, start: Long, want: Int): ByteArray {
        val until = System.currentTimeMillis() + 60_000
        while (true) {
            val have = td.send(TdApi.GetFileDownloadedPrefixSize(p.id, start)).size
            if (have > 0) return td.send(TdApi.ReadFilePart(p.id, start, minOf(have, want.toLong()))).data
            // Ask again when the play head jumped, and now and then in case the download stopped.
            if (asked != start) {
                td.send(TdApi.DownloadFile(p.id, 32, start, 0, false))
                asked = start
            }
            if (Thread.interrupted()) throw IOException("stopped")
            if (System.currentTimeMillis() > until) throw IOException("slow network")
            kotlinx.coroutines.delay(60)
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(private val td: TdClient) : DataSource.Factory {
        override fun createDataSource(): DataSource = TdStream(td)
    }

    companion object {
        private const val CHUNK = 256L * 1024
        fun uri(chatId: Long, ids: List<Long>): Uri = Uri.parse("fbtg://$chatId/${ids.joinToString(",")}")
    }
}
