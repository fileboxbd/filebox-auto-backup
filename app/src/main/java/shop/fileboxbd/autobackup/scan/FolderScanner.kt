package shop.fileboxbd.autobackup.scan

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.LocalFile
import shop.fileboxbd.autobackup.data.db.SourceFolder
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Kinds the scanner walks itself. WhatsApp chat and media have their own path (section 8). */
val SCANNED_KINDS = setOf("camera", "screenshot", "document", "download", "custom", "pictures", "video", "audio", "telegram")

@Singleton
class FolderScanner @Inject constructor(
    private val folders: FolderDao,
    private val files: FileDao,
    private val kv: shop.fileboxbd.autobackup.core.kv.KeyValueStore,
) {
    /** The defaults of screen 08: camera, WhatsApp chat, WhatsApp media, screenshots and documents ticked. */
    /**
     * The phone's own folders, like its storage settings show them. New ones are added for
     * older installs too; a folder the person already turned off stays off.
     */
    suspend fun ensureDefaults(storage: File = Environment.getExternalStorageDirectory()) {
        val tgNew = File(storage, "Android/media/org.telegram.messenger/Telegram")
        val defaults = listOf(
            SourceFolder(kind = "camera", path = File(storage, "DCIM/Camera").path, enabled = true, rule = "any"),
            SourceFolder(kind = "wa_chat", path = "whatsapp:chat", enabled = true, rule = "any"),
            SourceFolder(kind = "wa_media", path = "whatsapp:media", enabled = true, rule = "any"),
            SourceFolder(kind = "screenshot", path = File(storage, "Pictures/Screenshots").path, enabled = true, rule = "any"),
            SourceFolder(kind = "screenshot", path = File(storage, "DCIM/Screenshots").path, enabled = true, rule = "any"),
            SourceFolder(kind = "document", path = File(storage, "Documents").path, enabled = true, rule = "any"),
            SourceFolder(kind = "pictures", path = File(storage, "Pictures").path, enabled = true, rule = "any"),
            SourceFolder(kind = "video", path = File(storage, "Movies").path, enabled = true, rule = "any"),
            SourceFolder(kind = "audio", path = File(storage, "Music").path, enabled = true, rule = "any"),
            SourceFolder(kind = "audio", path = File(storage, "Recordings").path, enabled = true, rule = "any"),
            SourceFolder(kind = "download", path = File(storage, "Download").path, enabled = false, rule = "wifi"),
            SourceFolder(kind = "telegram", path = (if (tgNew.isDirectory) tgNew else File(storage, "Telegram")).path, enabled = false, rule = "wifi"),
        )
        defaults.forEach { folders.insert(it) } // unique path: existing rows are kept as they are
        // Once: the owner wants mobile data too (29 Dec), so the old Wi-Fi-only defaults are opened up.
        if (kv.getLong(KEY_MOBILE_MIGRATION) == null) {
            folders.all().filter { it.rule == "wifi" && it.kind in setOf("wa_media", "video", "audio") }
                .forEach { folders.update(it.copy(rule = "any")) }
            kv.putLong(KEY_MOBILE_MIGRATION, 1)
        }
    }

    /** Walks every enabled folder; new files become FOUND, changed ones CHANGED, gone ones are marked. */
    suspend fun scan(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        var found = 0
        val all = folders.all()
        // Pictures holds Screenshots, which is its own folder: walk each file only once.
        val ownPaths = all.map { File(it.path).absolutePath }.toSet()
        for (folder in all.filter { it.enabled && it.kind in SCANNED_KINDS }) {
            val dir = File(folder.path)
            val known = files.inFolder(folder.id).associateBy { it.relPath }
            val seen = HashSet<String>()
            if (dir.isDirectory) {
                dir.walkTopDown()
                    .onEnter { it == dir || (!it.name.startsWith(".") && it.absolutePath !in ownPaths) }
                    .filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".tmp") && it.length() > 0 }
                    .forEach { f ->
                        val rel = f.relativeTo(dir).invariantSeparatorsPath
                        seen += rel
                        val old = known[rel]
                        when {
                            old == null -> {
                                files.insert(LocalFile(folderId = folder.id, relPath = rel, size = f.length(), mtime = f.lastModified(), sha256 = null, state = FileState.FOUND, lastSeen = now))
                                found++
                            }
                            old.size != f.length() || old.mtime != f.lastModified() -> {
                                files.update(old.copy(size = f.length(), mtime = f.lastModified(), sha256 = null, state = FileState.CHANGED, lastSeen = now, deletedLocally = false, attempts = 0))
                                found++
                            }
                            old.deletedLocally -> files.update(old.copy(deletedLocally = false, lastSeen = now))
                        }
                    }
            }
            // Kept in the list (the copy stays in Telegram), just marked as gone from the phone.
            known.values.filter { it.relPath !in seen && !it.deletedLocally }.forEach {
                files.update(it.copy(deletedLocally = true))
            }
        }
        found
    }

    private companion object {
        const val KEY_MOBILE_MIGRATION = "folders_mobile_v1"
    }
}
