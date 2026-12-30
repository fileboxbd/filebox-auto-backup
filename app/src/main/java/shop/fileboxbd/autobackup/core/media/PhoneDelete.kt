package shop.fileboxbd.autobackup.core.media

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/** Deleting from the phone always goes through the system's own question (Android 11+). */
object PhoneDelete {
    fun uriOf(ctx: Context, f: File): Uri? {
        val base = MediaStore.Files.getContentUri("external")
        ctx.contentResolver.query(
            base, arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE),
            "${MediaStore.MediaColumns.DATA} = ?", arrayOf(f.absolutePath), null,
        )?.use {
            if (it.moveToFirst()) {
                val id = it.getLong(0)
                return when (it.getInt(1)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    else -> ContentUris.withAppendedId(base, id)
                }
            }
        }
        return null
    }

    /** The system's delete question for these files, or null on Android 10 and older (the app asks itself then). */
    fun request(ctx: Context, files: List<File>): IntentSender? {
        if (Build.VERSION.SDK_INT < 30) return null
        val uris = files.mapNotNull { runCatching { uriOf(ctx, it) }.getOrNull() }
        if (uris.isEmpty()) return null
        return MediaStore.createDeleteRequest(ctx.contentResolver, uris).intentSender
    }
}
