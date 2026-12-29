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
val SCANNED_KINDS = setOf("camera", "screenshot", "document", "download", "custom")

@Singleton
class FolderScanner @Inject constructor(
    private val folders: FolderDao,
    private val files: FileDao,
) {
    /** The defaults of screen 08: camera, WhatsApp chat, WhatsApp media, screenshots and documents ticked. */
    suspend fun ensureDefaults(storage: File = Environment.getExternalStorageDirectory()) {
        if (folders.all().isNotEmpty()) return
        val defaults = listOf(
            SourceFolder(kind = "camera", path = File(storage, "DCIM/Camera").path, enabled = true, rule = "any"),
            SourceFolder(kind = "wa_chat", path = "whatsapp:chat", enabled = true, rule = "any"),
            SourceFolder(kind = "wa_media", path = "whatsapp:media", enabled = true, rule = "wifi"),
            SourceFolder(kind = "screenshot", path = File(storage, "Pictures/Screenshots").path, enabled = true, rule = "any"),
            SourceFolder(kind = "screenshot", path = File(storage, "DCIM/Screenshots").path, enabled = true, rule = "any"),
            SourceFolder(kind = "document", path = File(storage, "Documents").path, enabled = true, rule = "any"),
            SourceFolder(kind = "download", path = File(storage, "Download").path, enabled = false, rule = "wifi"),
        )
        defaults.forEach { folders.insert(it) }
    }

    /** Walks every enabled folder; new files become FOUND, changed ones CHANGED, gone ones are marked. */
    suspend fun scan(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        var found = 0
        for (folder in folders.all().filter { it.enabled && it.kind in SCANNED_KINDS }) {
            val dir = File(folder.path)
            val known = files.inFolder(folder.id).associateBy { it.relPath }
            val seen = HashSet<String>()
            if (dir.isDirectory) {
                dir.walkTopDown()
                    .onEnter { it == dir || !it.name.startsWith(".") }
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
}
