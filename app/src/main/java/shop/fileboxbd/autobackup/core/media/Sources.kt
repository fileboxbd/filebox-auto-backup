package shop.fileboxbd.autobackup.core.media

import java.io.File

/** What kind of file it is, from the name. */
enum class MediaType { PHOTO, VIDEO, AUDIO, DOC, OTHER }

fun mediaTypeOf(name: String): MediaType = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp" -> MediaType.PHOTO
    "mp4", "mkv", "mov", "3gp", "webm", "avi", "m4v" -> MediaType.VIDEO
    "mp3", "m4a", "aac", "ogg", "opus", "wav", "amr", "flac" -> MediaType.AUDIO
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "odt" -> MediaType.DOC
    else -> MediaType.OTHER
}

/** Where a file came from, as the person knows it: the phone's own folders. */
enum class Source(val label: String) {
    CAMERA("ক্যামেরা"),
    WHATSAPP("WhatsApp"),
    SCREENSHOT("স্ক্রিনশট"),
    DOCUMENT("ডকুমেন্ট"),
    PICTURES("অন্য ছবি"),
    VIDEO("ভিডিও"),
    AUDIO("অডিও ও রেকর্ডিং"),
    DOWNLOAD("ডাউনলোড"),
    TELEGRAM("Telegram-এর ফাইল"),
    OTHER("অন্যান্য"),
}

/** The source of a path relative to the phone's storage, as written in the caption. */
fun sourceOfPath(path: String): Source {
    val p = path.lowercase()
    return when {
        p.startsWith("com.whatsapp") || p.contains("/com.whatsapp") || p.startsWith("whatsapp") -> Source.WHATSAPP
        p.startsWith("dcim/camera") -> Source.CAMERA
        p.contains("screenshot") -> Source.SCREENSHOT
        p.startsWith("documents") -> Source.DOCUMENT
        p.startsWith("download") -> Source.DOWNLOAD
        p.startsWith("movies") -> Source.VIDEO
        p.startsWith("music") || p.startsWith("recordings") || p.startsWith("podcasts") || p.startsWith("audiobooks") -> Source.AUDIO
        p.startsWith("pictures") || p.startsWith("dcim") -> Source.PICTURES
        p.contains("org.telegram") || p.startsWith("telegram") -> Source.TELEGRAM
        else -> Source.OTHER
    }
}

/** The source of a scanned folder kind. */
fun sourceOfKind(kind: String): Source = when (kind) {
    "camera" -> Source.CAMERA
    "wa_chat", "wa_media" -> Source.WHATSAPP
    "screenshot" -> Source.SCREENSHOT
    "document" -> Source.DOCUMENT
    "pictures", "gallery" -> Source.PICTURES
    "video" -> Source.VIDEO
    "audio" -> Source.AUDIO
    "download" -> Source.DOWNLOAD
    "telegram" -> Source.TELEGRAM
    else -> Source.OTHER
}

fun kindLabel(kind: String, path: String): String = when (kind) {
    "wa_chat" -> "WhatsApp চ্যাট"
    "wa_media" -> "WhatsApp-এর ছবি, ভিডিও, ভয়েস"
    "screenshot" -> "স্ক্রিনশট (" + (File(path).parentFile?.name ?: "") + ")"
    "audio" -> "অডিও (" + File(path).name + ")"
    "custom" -> File(path).name
    "gallery" -> "গ্যালারির বাকি ছবি ও ভিডিও"
    else -> sourceOfKind(kind).label
}
