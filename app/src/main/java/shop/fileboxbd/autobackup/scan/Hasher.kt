package shop.fileboxbd.autobackup.scan

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object Hasher {
    private const val BUF = 1 shl 20

    fun sha256(input: InputStream, onBytes: (Long) -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUF)
        var total = 0L
        input.use { s ->
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                total += n
                onBytes(total)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(file: File, onBytes: (Long) -> Unit = {}): String = sha256(file.inputStream(), onBytes)
}
