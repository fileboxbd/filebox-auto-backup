package shop.fileboxbd.autobackup.engine

/** Order on mobile data (section 7): documents, then WhatsApp chats, then new photos. Video waits for Wi-Fi. */
object Priority {
    private val video = setOf("mp4", "mkv", "3gp", "mov", "webm", "avi", "m4v")

    fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in video

    fun rank(kind: String, name: String): Int = when {
        kind == "document" || kind == "alldocs" -> 0
        kind == "wa_chat" -> 1
        isVideo(name) -> 9
        kind == "camera" || kind == "screenshot" -> 2
        else -> 3
    }

    /** May this file go now? Video and Wi-Fi-only folders never use mobile data. */
    fun allowedOnMobile(kind: String, name: String, folderRule: String): Boolean =
        folderRule != "wifi" && !isVideo(name)
}
