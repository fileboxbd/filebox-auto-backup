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

    fun canMake(name: String) = mediaTypeOf(name).let { it == MediaType.PHOTO || it == MediaType.VIDEO }

    /** A picture at most [max] pixels wide, or null when the file is not a photo or video. */
    @Suppress("DEPRECATION")
    fun make(file: File, max: Int = 320): Bitmap? = runCatching {
        when (mediaTypeOf(file.name)) {
            MediaType.PHOTO -> if (Build.VERSION.SDK_INT >= 29) {
                ThumbnailUtils.createImageThumbnail(file, Size(max, max), null)
            } else {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, o)
                var s = 1
                while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
            }
            MediaType.VIDEO -> if (Build.VERSION.SDK_INT >= 29) {
                ThumbnailUtils.createVideoThumbnail(file, Size(max, max), null)
            } else {
                ThumbnailUtils.createVideoThumbnail(file.path, MediaStore.Images.Thumbnails.MINI_KIND)
            }
            else -> null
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
