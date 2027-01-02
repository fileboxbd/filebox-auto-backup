package shop.fileboxbd.autobackup.restore

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.PhoneFile
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.scan.Hasher
import shop.fileboxbd.autobackup.telegram.TdClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class Junk { ALL_SAFE, OLD_VIDEO, DUPLICATE, SCREENSHOT, BIG, APK }

/** [id] is the local_file row, or 0 for an APK (those are not backed up). */
data class JunkFile(val id: Long, val file: File, val size: Long, val mtime: Long, val sha: String?)

data class CleanResult(val deleted: Int, val bytes: Long, val kept: Int)

/**
 * Finds what can go from the phone and deletes it, but only after looking again that the same
 * bytes are in Telegram (section 9). WhatsApp's chat files never appear here.
 */
@Singleton
class PhoneCleaner @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val files: FileDao,
    private val remote: RemoteDao,
    private val td: TdClient,
) {
    suspend fun find(): Map<Junk, List<JunkFile>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val old = now - 90L * 24 * 3600 * 1000
        val safe = files.onPhone().filter { it.state == FileState.VERIFIED && it.sha256 != null }
            .map { JunkFile(it.id, it.file, it.size, it.mtime, it.sha256) }
            .filter { it.file.isFile && it.file.length() == it.size }.distinctBy { it.file.path }
        mapOf(
            Junk.ALL_SAFE to safe.sortedByDescending { it.size },
            Junk.OLD_VIDEO to safe.filter { it.mtime < old && mediaTypeOf(it.file.name) == MediaType.VIDEO }.sortedByDescending { it.size },
            Junk.DUPLICATE to extraCopies(safe),
            Junk.SCREENSHOT to safe.filter { it.mtime < old && it.file.path.contains("screenshot", ignoreCase = true) },
            Junk.BIG to safe.filter { it.size >= BIG }.sortedByDescending { it.size },
            Junk.APK to apks(),
        )
    }

    /** Sizes by type of everything found on the phone, backed up or not. */
    suspend fun byType(): Map<MediaType, Long> = withContext(Dispatchers.IO) {
        files.onPhone().distinctBy { it.file.path }.groupBy { mediaTypeOf(it.relPath) }.mapValues { (_, v) -> v.sumOf(PhoneFile::size) }
    }

    /** Installers whose app is already on the phone in this version or a newer one. */
    private fun apks(): List<JunkFile> {
        val root = Environment.getExternalStorageDirectory()
        val pm = ctx.packageManager
        return root.walkTopDown().onEnter { it == root || (it.name != "Android" && !it.name.startsWith(".")) }.onFail { _, _ -> }
            .filter { it.isFile && it.extension.equals("apk", true) }
            .filter { f ->
                runCatching {
                    val a = pm.getPackageArchiveInfo(f.path, 0) ?: return@runCatching false
                    val on = pm.getPackageInfo(a.packageName, 0)
                    code(on) >= code(a)
                }.getOrDefault(false)
            }.map { JunkFile(0, it, it.length(), it.lastModified(), null) }.sortedByDescending { it.size }.toList()
    }

    @Suppress("DEPRECATION")
    private fun code(p: android.content.pm.PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    /** Checks each file against Telegram, then deletes it. [onStep] gets how many are done. */
    suspend fun delete(list: List<JunkFile>, onStep: (Int) -> Unit): CleanResult = withContext(Dispatchers.IO) {
        var n = 0
        var bytes = 0L
        var kept = 0
        val gone = ArrayList<String>()
        for ((i, x) in list.withIndex()) {
            onStep(i)
            val ok = if (x.sha == null) x.file.extension.equals("apk", true) else runCatching { inTelegram(x) }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                false
            }
            if (ok && x.file.delete()) {
                if (x.id > 0) files.goneFromPhone(x.id)
                gone += x.file.path
                n++
                bytes += x.size
            } else kept++
        }
        gone.chunked(200).forEach { MediaScannerConnection.scanFile(ctx, it.toTypedArray(), null, null) }
        CleanResult(n, bytes, kept)
    }

    /** The bytes on the phone are still those that were sent, and every part is in the group in full size. */
    private suspend fun inTelegram(x: JunkFile): Boolean {
        if (!x.file.isFile || x.file.length() != x.size) return false
        val parts = remote.ofFile(x.id).filter { it.target == "tg_main" && it.sha256 == x.sha }.sortedBy { it.partNo }.distinctBy { it.partNo }
        if (parts.isEmpty() || parts.size != parts.first().partTotal) return false
        var total = 0L
        for (p in parts) {
            val doc = (td.send(TdApi.GetMessage(p.chatId, p.messageId)).content as? TdApi.MessageDocument)?.document?.document ?: return false
            total += if (doc.size > 0) doc.size else doc.expectedSize
        }
        return total == x.size && Hasher.sha256(x.file) == x.sha
    }

    companion object {
        const val BIG = 100L * 1024 * 1024

        /** All but the oldest of each set of equal files. */
        fun extraCopies(l: List<JunkFile>): List<JunkFile> =
            l.groupBy { it.sha }.values.filter { it.size > 1 }.flatMap { same -> same.sortedWith(compareBy({ it.mtime }, { it.file.path.length })).drop(1) }
    }
}
