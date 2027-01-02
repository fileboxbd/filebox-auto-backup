package shop.fileboxbd.autobackup.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.io.File
import java.io.FileOutputStream

/** Small pictures for photos and videos, made on the phone. Nothing leaves the phone from here. */
object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(key: String): Bitmap? = cache.get(key)

    fun put(key: String, b: Bitmap) {
        cache.put(key, b)
    }

    /** Photos, videos, and the first page of a PDF. */
    fun canMake(name: String) = isPdf(name) || mediaTypeOf(name).let { it == MediaType.PHOTO || it == MediaType.VIDEO }

    fun isPdf(name: String) = name.endsWith(".pdf", ignoreCase = true)

    /** A picture at most [max] pixels wide, or null when the file is not a photo or video. */
    @Suppress("DEPRECATION")
    fun make(file: File, max: Int = 320): Bitmap? = when (mediaTypeOf(file.name)) {
        MediaType.PHOTO -> (if (Build.VERSION.SDK_INT >= 29) runCatching { ThumbnailUtils.createImageThumbnail(file, Size(max, max), null) }.getOrNull() else null)
            ?: decodeSampled(file.path, max)
        MediaType.VIDEO -> (if (Build.VERSION.SDK_INT >= 29) runCatching { ThumbnailUtils.createVideoThumbnail(file, Size(max, max), null) }.getOrNull() else null)
            ?: runCatching { ThumbnailUtils.createVideoThumbnail(file.path, MediaStore.Images.Thumbnails.MINI_KIND) }.getOrNull()
            ?: frame(file.path, max)
        MediaType.DOC -> if (isPdf(file.name)) PdfPages.firstPage(file, max) else null
        else -> null
    }

    /** Plain decode at a smaller size; works for JPEG, PNG, WebP and GIF. */
    fun decodeSampled(path: String, max: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return@runCatching null
        var s = 1
        while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    private fun frame(path: String, max: Int): Bitmap? = runCatching {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(path)
            val b = r.getFrameAtTime(1_000_000) ?: return@runCatching null
            val scale = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
            if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true) else b
        } finally {
            r.release()
        }
    }.getOrNull()

    fun local(file: File): Bitmap? {
        val key = "l:" + file.path + ":" + file.lastModified()
        cached(key)?.let { return it }
        return make(file)?.also { put(key, it) }
    }

    /** JPEG for Telegram's own preview of a document (at most 320 px and 200 KB). */
    fun jpegFor(file: File, dir: File): Triple<File, Int, Int>? {
        if (!canMake(file.name)) return null
        val b = make(file, 320) ?: return null
        val scale = minOf(1f, 320f / maxOf(b.width, b.height))
        val s = if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true) else b
        dir.mkdirs()
        val out = File(dir, "thumb-" + System.nanoTime() + ".jpg")
        for (q in intArrayOf(80, 60, 40)) {
            FileOutputStream(out).use { s.compress(Bitmap.CompressFormat.JPEG, q, it) }
            if (out.length() <= 200 * 1024) return Triple(out, s.width, s.height)
        }
        out.delete()
        return null
    }
}
