package shop.fileboxbd.autobackup.whatsapp

import java.io.File
import java.security.MessageDigest

/** The two WhatsApp apps and where they keep files (section 8.3). */
enum class WaApp(val pkg: String, val label: String, private val newRel: String, private val oldRel: String) {
    WHATSAPP("com.whatsapp", "WhatsApp", "Android/media/com.whatsapp/WhatsApp", "WhatsApp"),
    BUSINESS("com.whatsapp.w4b", "WhatsApp Business", "Android/media/com.whatsapp.w4b/WhatsApp Business", "WhatsApp Business");

    fun newRoot(storage: File) = File(storage, newRel)
    fun oldRoot(storage: File) = File(storage, oldRel)

    companion object {
        fun of(pkg: String) = entries.firstOrNull { it.pkg == pkg }
    }
}

data class WaFile(val rel: String, val size: Long, val mtime: Long)

data class WaBackupInfo(val root: File, val newest: WaFile?, val cryptExt: String?) {
    val encrypted: Boolean get() = cryptExt == "crypt15"
}

object WaLayout {
    const val DATABASES = "Databases"
    const val BACKUPS = "Backups"
    const val MEDIA = "Media"

    /** Both paths are checked; the one with the newest msgstore wins (section 8.3). */
    fun findRoot(app: WaApp, storage: File): File? {
        val candidates = listOf(app.newRoot(storage), app.oldRoot(storage)).filter { File(it, DATABASES).isDirectory }
        return candidates.maxByOrNull { newestMsgstore(it)?.mtime ?: -1 }
    }

    /** Every place this app keeps media; an old folder can still hold files after WhatsApp moved. */
    fun mediaRoots(app: WaApp, storage: File): List<File> =
        listOf(app.newRoot(storage), app.oldRoot(storage)).filter { mediaDirs(it).isNotEmpty() }

    /** Media/, and a second account's own accounts/<id>/Media/. */
    private fun mediaDirs(root: File): List<String> =
        (listOf(MEDIA) + (File(root, "accounts").listFiles()?.map { "accounts/${it.name}/$MEDIA" } ?: emptyList()))
            .filter { File(root, it).isDirectory }

    fun info(root: File): WaBackupInfo {
        val newest = newestMsgstore(root)
        val ext = newest?.rel?.substringAfterLast('.', "")?.takeIf { it.startsWith("crypt") }
        return WaBackupInfo(root, newest, ext)
    }

    private fun newestMsgstore(root: File): WaFile? =
        list(root, DATABASES).filter { it.rel.substringAfterLast('/').startsWith("msgstore") }.maxByOrNull { it.mtime }

    /** Every file under one top folder, path relative to [root]. */
    fun list(root: File, top: String, skipHidden: Boolean = false): List<WaFile> {
        val base = File(root, top)
        if (!base.isDirectory) return emptyList()
        val out = ArrayList<WaFile>()
        base.walkTopDown()
            .onEnter { dir -> !(skipHidden && dir != base && dir.name.startsWith(".")) }
            .filter { it.isFile }
            .forEach { f ->
                if (skipHidden && (f.name.startsWith(".") || f.name.endsWith(".tmp"))) return@forEach
                out += WaFile(f.relativeTo(root).invariantSeparatorsPath, f.length(), f.lastModified())
            }
        return out
    }

    /** A chat snapshot is the whole of Databases/ and Backups/ (section 8.4). */
    fun chatFiles(root: File): List<WaFile> = (list(root, DATABASES) + list(root, BACKUPS)).sortedBy { it.rel }

    /** Media without .Statuses, .trash, thumbnails and temporary files (section 8.5). */
    fun mediaFiles(root: File): List<WaFile> = mediaDirs(root)
        .flatMap { list(root, it, skipHidden = true) }
        .filter { it.size > 0 } // Telegram refuses empty files
        .sortedBy { it.rel }

    /** Names, sizes and times of Databases/ and Backups/, hashed. Same value means nothing changed. */
    fun fingerprint(root: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        for (f in chatFiles(root)) md.update("${f.rel}|${f.size}|${f.mtime}\n".toByteArray())
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
