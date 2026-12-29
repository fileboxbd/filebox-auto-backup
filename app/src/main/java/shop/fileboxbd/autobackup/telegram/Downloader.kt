package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.caption.Caption
import shop.fileboxbd.autobackup.scan.Hasher
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Downloader @Inject constructor(
    private val td: TdClient,
) {
    /** Downloads every part in order, joins them into [out], then checks SHA-256 against the caption. */
    suspend fun download(
        chatId: Long,
        messageIds: List<Long>,
        out: File,
        onProgress: (TransferProgress) -> Unit = {},
    ): DownloadResult = withContext(Dispatchers.IO) {
        out.parentFile?.mkdirs()
        var expected: String? = null
        out.outputStream().use { os ->
            for ((i, id) in messageIds.withIndex()) {
                val msg = td.send(TdApi.GetMessage(chatId, id))
                if (expected == null) expected = msg.captionText()?.let { Caption.parse(it)?.sha256 }
                val f = msg.documentFile() ?: error("message has no document")
                val need = f.size + RESERVE
                if ((out.parentFile ?: out).usableSpace < need) throw NoSpaceException(need)
                val local = receive(f, i + 1, messageIds.size, onProgress)
                File(local.local.path).inputStream().use { it.copyTo(os, 1 shl 20) }
                runCatching { td.send(TdApi.DeleteFile(f.id)) } // free TDLib's own copy
            }
        }
        val total = out.length()
        val sha = Hasher.sha256(out) { onProgress(TransferProgress.Checking(it, total)) }
        DownloadResult(out, sha, expected)
    }

    private suspend fun receive(
        f: TdApi.File,
        part: Int,
        parts: Int,
        onProgress: (TransferProgress) -> Unit,
    ): TdApi.File = coroutineScope {
        val watcher = launch {
            td.updates.collect { u ->
                if (u is TdApi.UpdateFile && u.file.id == f.id) {
                    onProgress(TransferProgress.Receiving(part, parts, u.file.local.downloadedSize, f.size))
                }
            }
        }
        try {
            td.send(TdApi.DownloadFile(f.id, 32, 0, 0, true))
        } finally {
            watcher.cancel()
        }
    }

    private companion object {
        const val RESERVE = 50L * 1024 * 1024
    }
}
