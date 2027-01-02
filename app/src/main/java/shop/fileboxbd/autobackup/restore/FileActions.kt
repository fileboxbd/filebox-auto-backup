package shop.fileboxbd.autobackup.restore

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.data.Library
import shop.fileboxbd.autobackup.telegram.freeName
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Download, share, open and zip, for one file or many. */
@Singleton
class FileActions @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val lib: Library,
    private val fetch: FileFetch,
) {
    /** The bytes: from the phone when they are still here, else fetched into the app's cache. */
    suspend fun get(i: Item, onProgress: (Float) -> Unit = {}): File =
        withContext(Dispatchers.IO) { lib.sameFile(i) } ?: fetch.view(i.remote ?: error("gone"), onProgress)

    /** Into Download/FileBox Restore. */
    suspend fun download(i: Item, onProgress: (Float) -> Unit = {}): File {
        i.remote?.let { return fetch.fetch(it, onProgress) }
        return i.phone!!.file
    }

    fun uriOf(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    fun share(files: List<File>): Boolean = runCatching {
        val uris = ArrayList(files.map { uriOf(it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType(mime(files[0])).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        LockState.expectReturn()
        ctx.startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    fun open(f: File): Boolean = runCatching {
        LockState.expectReturn()
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** One ZIP of all [items] in Download/FileBox Restore. */
    suspend fun zip(items: List<Item>, name: String, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FileBox Restore").apply { mkdirs() }
        val out = freeName(dir, name.removeSuffix(".zip") + ".zip")
        try {
            val used = HashSet<String>()
            ZipOutputStream(out.outputStream().buffered()).use { z ->
                items.forEachIndexed { n, i ->
                    val f = get(i) { onProgress((n + it) / items.size) }
                    var e = i.name
                    var k = 1
                    while (!used.add(e)) e = "${k++}-${i.name}"
                    z.putNextEntry(ZipEntry(e))
                    f.inputStream().use { it.copyTo(z, 1 shl 20) }
                    z.closeEntry()
                    onProgress((n + 1f) / items.size)
                }
            }
        } catch (e: Exception) {
            out.delete()
            throw e
        }
        MediaScannerConnection.scanFile(ctx, arrayOf(out.path), null, null)
        out
    }
}
