package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.InputStream

/** Something to upload: a file path, or a document the user picked (content URI). */
interface UploadSource {
    val name: String
    val size: Long
    val mtime: Long
    /** Real path TDLib can read directly, or null when the bytes must be copied first. */
    val localPath: String?
    fun open(): InputStream
}

class FileSource(private val file: File) : UploadSource {
    override val name: String get() = file.name
    override val size: Long get() = file.length()
    override val mtime: Long get() = file.lastModified() / 1000
    override val localPath: String get() = file.absolutePath
    override fun open(): InputStream = file.inputStream()
}

data class TransferDirs(val cache: File)

data class UploadedPart(val partNo: Int, val messageId: Long, val fileId: Int, val remoteSize: Long, val localSize: Long) {
    val sizeMatches: Boolean get() = remoteSize == localSize
}

data class UploadResult(val sha256: String, val size: Long, val parts: List<UploadedPart>) {
    /** Section 6: the message is in the group and every part's remote size equals the original. */
    val verified: Boolean get() = parts.isNotEmpty() && parts.all { it.sizeMatches }
}

data class DownloadResult(val file: File, val sha256: String, val expectedSha256: String?) {
    val matches: Boolean get() = expectedSha256 != null && sha256 == expectedSha256
}

sealed interface TransferProgress {
    data class Hashing(val done: Long, val total: Long) : TransferProgress
    data class Preparing(val part: Int, val parts: Int) : TransferProgress
    data class Sending(val part: Int, val parts: Int, val done: Long, val total: Long) : TransferProgress
    data class Receiving(val part: Int, val parts: Int, val done: Long, val total: Long) : TransferProgress
    data class Checking(val done: Long, val total: Long) : TransferProgress
}

/** Not enough free space on the phone for a part (section 13). */
class NoSpaceException(val neededBytes: Long) : Exception("not enough free space")

internal fun TdApi.Message.documentFile(): TdApi.File? = (content as? TdApi.MessageDocument)?.document?.document

internal fun TdApi.Message.captionText(): String? = (content as? TdApi.MessageDocument)?.caption?.text

object Parts {
    /** 512 MiB pieces keep each file under Telegram's 2 GB limit and limit what a lost connection costs. */
    const val PART_SIZE: Long = 512L * 1024 * 1024

    fun count(size: Long, partSize: Long = PART_SIZE): Int =
        if (size <= partSize) 1 else ((size + partSize - 1) / partSize).toInt()

    fun range(index: Int, size: Long, partSize: Long = PART_SIZE): LongRange {
        val start = index * partSize
        val end = minOf(size, start + partSize)
        return start until end
    }
}
