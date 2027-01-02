package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.caption.Caption
import shop.fileboxbd.autobackup.scan.Hasher
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Uploader @Inject constructor(
    private val td: TdClient,
    private val dirs: TransferDirs,
) {
    /**
     * Uploads one file as documents (content type detection off, so quality is kept).
     * Files over 512 MiB go up in parts made one at a time in the cache and deleted right away.
     */
    suspend fun upload(
        src: UploadSource,
        relPath: String,
        kind: String,
        deviceId: String,
        chatId: Long,
        onProgress: (TransferProgress) -> Unit = {},
    ): UploadResult = withContext(Dispatchers.IO) {
        val size = src.size
        val sha = Hasher.sha256(src.open()) { onProgress(TransferProgress.Hashing(it, size)) }
        val total = Parts.count(size)
        val parts = ArrayList<UploadedPart>(total)
        for (i in 0 until total) {
            val range = Parts.range(i, size)
            val len = range.last - range.first + 1
            onProgress(TransferProgress.Preparing(i + 1, total))
            val direct = if (total == 1) src.localPath else null
            val temp = if (direct == null) writePart(src, range.first, len, sha, i, total) else null
            // Telegram's own small preview, so the files screen can show the picture later.
            val thumb = if (i == 0 && kind != "vault" && src.localPath != null) {
                runCatching { shop.fileboxbd.autobackup.core.media.Thumbs.jpegFor(java.io.File(src.localPath!!), dirs.cache) }.getOrNull()
            } else null
            try {
                val caption = Caption(kind, deviceId, relPath, size, src.mtime, sha, i + 1, total).toJson()
                parts += sendPart(chatId, direct ?: temp!!.absolutePath, caption, i + 1, total, len, onProgress, thumb)
            } finally {
                thumb?.first?.delete()
                temp?.delete()
                temp?.parentFile?.delete()
            }
        }
        UploadResult(sha, size, parts)
    }

    private fun writePart(src: UploadSource, offset: Long, len: Long, sha: String, index: Int, total: Int): File {
        val dir = File(dirs.cache, "upload/" + sha.take(16)).apply { mkdirs() }
        if (dir.usableSpace < len + RESERVE) throw NoSpaceException(len + RESERVE)
        val name = if (total == 1) src.name else "%s.part%02d".format(src.name, index + 1)
        val out = File(dir, name)
        src.open().use { input ->
            var skipped = 0L
            while (skipped < offset) {
                val n = input.skip(offset - skipped)
                if (n <= 0) {
                    if (input.read() < 0) error("source ended early")
                    skipped += 1
                } else skipped += n
            }
            out.outputStream().use { os ->
                val buf = ByteArray(1 shl 20)
                var left = len
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) error("source ended early")
                    os.write(buf, 0, n)
                    left -= n
                }
            }
        }
        return out
    }

    private suspend fun sendPart(
        chatId: Long,
        path: String,
        caption: String,
        partNo: Int,
        total: Int,
        len: Long,
        onProgress: (TransferProgress) -> Unit,
        thumb: Triple<java.io.File, Int, Int>? = null,
    ): UploadedPart {
        var attempt = 0
        var preview = thumb
        while (true) {
            try {
                return sendOnce(chatId, path, caption, partNo, total, len, onProgress, preview)
            } catch (e: TdException) {
                if (e.code == 400 && preview != null) {
                    preview = null // maybe only the small preview was refused
                    continue
                }
                val wait = e.retryAfter
                if (wait == null || attempt >= MAX_FLOOD_RETRIES) throw e
                attempt++
                delay(wait * 1000L) // wait as long as Telegram asked, then go on
            }
        }
    }

    private suspend fun sendOnce(
        chatId: Long,
        path: String,
        caption: String,
        partNo: Int,
        total: Int,
        len: Long,
        onProgress: (TransferProgress) -> Unit,
        thumb: Triple<java.io.File, Int, Int>? = null,
    ): UploadedPart = coroutineScope {
        val fileId = AtomicInteger(0)
        val watcher = launch {
            td.updates.collect { u ->
                if (u is TdApi.UpdateFile && u.file.id == fileId.get()) {
                    onProgress(TransferProgress.Sending(partNo, total, u.file.remote.uploadedSize, len))
                }
            }
        }
        try {
            val content = TdApi.InputMessageDocument(
                TdApi.InputDocument(
                    TdApi.InputFileLocal(path),
                    thumb?.let { TdApi.InputThumbnail(TdApi.InputFileLocal(it.first.absolutePath), it.second, it.third) },
                    true,
                ),
                TdApi.FormattedText(caption, emptyArray()),
            )
            val options = TdApi.MessageSendOptions().apply {
                disableNotification = true
                fromBackground = true
            }
            val sent = td.sendAndConfirm(TdApi.SendMessage(chatId, null, null, options, null, content)) { queued ->
                fileId.set(queued.documentFile()?.id ?: 0)
            }
            // Read it back from the group to be sure it is there.
            val stored = td.send(TdApi.GetMessage(chatId, sent.id))
            val f = stored.documentFile() ?: error("message has no document")
            val remoteSize = if (f.size > 0) f.size else f.expectedSize
            onProgress(TransferProgress.Sending(partNo, total, len, len))
            UploadedPart(partNo, sent.id, f.id, remoteSize, len)
        } finally {
            watcher.cancel()
        }
    }

    companion object {
        private const val RESERVE = 50L * 1024 * 1024
        private const val MAX_FLOOD_RETRIES = 5
    }
}
