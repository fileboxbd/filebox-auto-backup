package shop.fileboxbd.autobackup.core.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors

fun iconFor(name: String): ImageVector = when (mediaTypeOf(name)) {
    MediaType.PHOTO -> FbIcons.Image
    MediaType.VIDEO -> FbIcons.Play
    MediaType.AUDIO -> FbIcons.Music
    MediaType.DOC -> FbIcons.Doc
    MediaType.OTHER -> FbIcons.Folder
}

/** The picture of a photo or video, loaded in the background; an icon for everything else. */
@Composable
fun ThumbBox(key: String, name: String, modifier: Modifier, contentDescription: String? = null, loader: suspend () -> Bitmap?) {
    val c = LocalFileBoxColors.current
    val canShow = Thumbs.canMake(name)
    val bmp by produceState(initialValue = Thumbs.cached(key), key) {
        if (value == null && canShow) value = withContext(Dispatchers.IO) { runCatching { loader() }.getOrNull() }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(c.background), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(iconFor(name), contentDescription = contentDescription, tint = c.textMuted, modifier = Modifier.size(26.dp))
        }
        if (mediaTypeOf(name) == MediaType.VIDEO && b != null) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Icon(FbIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}
