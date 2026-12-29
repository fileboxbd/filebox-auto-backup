package shop.fileboxbd.autobackup.whatsapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.scan.Hasher
import java.io.File

data class SnapshotFile(val rel: String, val size: Long, val sha256: String)

data class LocalSnapshot(
    val id: String,
    val app: WaApp,
    val takenAt: Long,
    val waBackupTime: Long,
    val cryptExt: String?,
    val fingerprint: String,
    val dir: File,
    val files: List<SnapshotFile>,
) {
    val totalSize: Long get() = files.sumOf { it.size }
}

class WhatsAppBusyException : Exception("WhatsApp is still writing its backup")
class NoBackupException : Exception("no WhatsApp backup files")

/**
 * Copies Databases/ and Backups/ exactly as they are (section 8.4):
 * fingerprint, wait until WhatsApp stops writing, copy, hash, fingerprint again.
 */
class SnapshotMaker(
    private val settleMillis: Long = 60_000,
    private val maxTries: Int = 5,
) {
    suspend fun make(
        app: WaApp,
        root: File,
        workDir: File,
        now: Long = System.currentTimeMillis(),
        onStatus: (String) -> Unit = {},
    ): LocalSnapshot = withContext(Dispatchers.IO) {
        repeat(maxTries) {
            val before = WaLayout.fingerprint(root)
            val files = WaLayout.chatFiles(root)
            if (files.isEmpty()) throw NoBackupException()
            onStatus("WAITING")
            delay(settleMillis)
            if (WaLayout.fingerprint(root) != before) return@repeat // WhatsApp is writing, try again

            val id = now.toString()
            val dir = File(workDir, "${app.pkg}/$id")
            dir.deleteRecursively()
            dir.mkdirs()
            val need = files.sumOf { it.size } + RESERVE
            if (dir.usableSpace < need) throw shop.fileboxbd.autobackup.telegram.NoSpaceException(need)

            onStatus("COPYING")
            val copied = files.map { f ->
                val src = File(root, f.rel)
                val dst = File(dir, f.rel)
                dst.parentFile?.mkdirs()
                src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                SnapshotFile(f.rel, dst.length(), Hasher.sha256(dst))
            }
            if (WaLayout.fingerprint(root) == before) {
                val info = WaLayout.info(root)
                return@withContext LocalSnapshot(
                    id = id,
                    app = app,
                    takenAt = now,
                    waBackupTime = info.newest?.mtime ?: 0,
                    cryptExt = info.cryptExt,
                    fingerprint = before,
                    dir = dir,
                    files = copied,
                )
            }
            dir.deleteRecursively() // changed while copying: throw the copy away and start again
        }
        throw WhatsAppBusyException()
    }

    private companion object {
        const val RESERVE = 50L * 1024 * 1024
    }
}
