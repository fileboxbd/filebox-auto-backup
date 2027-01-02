package shop.fileboxbd.autobackup.core.media

import java.io.File

/** What kind of file it is, from the name. */
enum class MediaType { PHOTO, VIDEO, AUDIO, DOC, OTHER }

fun mediaTypeOf(name: String): MediaType = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp", "avif", "jfif", "dng", "tif", "tiff" -> MediaType.PHOTO
    "mp4", "mkv", "mov", "3gp", "webm", "avi", "m4v", "3gpp", "mpg", "mpeg", "flv", "wmv" -> MediaType.VIDEO
    "mp3", "m4a", "aac", "ogg", "opus", "wav", "amr", "flac", "wma", "mid" -> MediaType.AUDIO
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "odt", "ods", "odp", "epub" -> MediaType.DOC
    else -> MediaType.OTHER
}

/** The three folders people see (owner, 2 Jan): everything from the phone's gallery, WhatsApp, documents. */
enum class Source(val label: String) {
    GALLERY("গ্যালারি"),
    WHATSAPP("WhatsApp"),
    DOCUMENT("ডকুমেন্ট"),
}

/**
 * The folder of a path, as written in the caption. WhatsApp keeps all of its own files; of the rest,
 * photos, videos and sound go to the gallery wherever they sit, and anything else is a document.
 */
fun sourceOfPath(path: String): Source {
    val p = path.lowercase()
    if (p.startsWith("com.whatsapp") || p.contains("/com.whatsapp") || p.startsWith("whatsapp")) return Source.WHATSAPP
    return when (mediaTypeOf(path)) {
        MediaType.PHOTO, MediaType.VIDEO, MediaType.AUDIO -> Source.GALLERY
        MediaType.DOC, MediaType.OTHER -> Source.DOCUMENT
    }
}

/** Scanned folder kinds that together make the gallery. */
val GALLERY_KINDS = setOf("camera", "gallery", "screenshot", "pictures", "video", "audio")

/** What is being uploaded now: by its folder kind and, for mixed folders, its name. */
fun labelOf(kind: String, name: String): String = when (kind) {
    "wa_chat" -> "WhatsApp চ্যাট"
    "wa_media" -> Source.WHATSAPP.label
    else -> sourceOfPath(name).label
}

fun kindLabel(kind: String, path: String): String = when (kind) {
    "wa_chat" -> "WhatsApp চ্যাট"
    "wa_media" -> "WhatsApp-এর ছবি, ভিডিও, ভয়েস"
    "document", "alldocs" -> "ডকুমেন্ট"
    "download" -> "ডাউনলোড ফোল্ডার"
    "telegram" -> "Telegram-এর ফাইল"
    "custom" -> File(path).name
    else -> Source.GALLERY.label
}
