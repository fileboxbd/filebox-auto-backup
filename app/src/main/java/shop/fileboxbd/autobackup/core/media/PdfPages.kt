package shop.fileboxbd.autobackup.core.media

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File

/** Pages of a PDF as pictures. PdfRenderer allows one open page at a time, hence the locks. */
class PdfPages(file: File) : Closeable {
    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val pdf = try {
        PdfRenderer(fd)
    } catch (e: Exception) {
        fd.close() // password protected or broken
        throw e
    }
    private var closed = false
    val count: Int = pdf.pageCount

    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed || index !in 0 until count) return null
        return pdf.openPage(index).use { page ->
            val h = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, width * 4)
            Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        pdf.close()
    }

    companion object {
        fun firstPage(file: File, width: Int): Bitmap? = runCatching { PdfPages(file).use { it.render(0, width) } }.getOrNull()
    }
}
