package shop.fileboxbd.autobackup.scan

import kotlinx.coroutines.sync.withLock
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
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
    @dagger.hilt.android.qualifiers.ApplicationContext private val ctx: android.content.Context,
    private val folders: FolderDao,
    private val files: FileDao,
    private val kv: shop.fileboxbd.autobackup.core.kv.KeyValueStore,
    private val remote: shop.fileboxbd.autobackup.data.db.RemoteDao,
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
            // Every photo and video the gallery shows, wherever it sits (owner, 29 Dec: 800 in the gallery, 400 up).
            SourceFolder(kind = "gallery", path = GALLERY, enabled = true, rule = "any"),
            // PDF, Word and other documents wherever they sit, Download included (owner, 2 Jan: nothing may be left out).
            SourceFolder(kind = "alldocs", path = ALL_DOCS, enabled = folders.all().firstOrNull { it.kind == "document" }?.enabled ?: true, rule = "any"),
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
    suspend fun scan(now: Long = System.currentTimeMillis()): Int = lock.withLock { withContext(Dispatchers.IO) {
        var found = 0
        val all = folders.all()
        // Pictures holds Screenshots, which is its own folder: walk each file only once.
        val ownPaths = all.map { File(it.path).absolutePath }.toSet()
        val gallery = all.firstOrNull { it.kind == "gallery" && it.enabled }
        val docs = all.firstOrNull { it.kind == "alldocs" && it.enabled }
        if (gallery != null || docs != null) {
            val (media, documents) = everywhere()
            gallery?.let { found += scanList(it, media, all, now) }
            docs?.let { found += scanList(it, documents, all, now) }
        }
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
                            old == null && known(folder, rel, f, now) -> Unit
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
    } }

    /** A folder that just got its own backup: files that went up earlier as part of the gallery or documents stay "up". */
    private suspend fun known(folder: SourceFolder, rel: String, f: File, now: Long): Boolean {
        val twin = files.uploadedAt(f.absolutePath.removePrefix("/"), f.length(), f.lastModified()) ?: return false
        val id = files.insert(LocalFile(folderId = folder.id, relPath = rel, size = twin.size, mtime = twin.mtime, sha256 = twin.sha256, state = FileState.VERIFIED, lastSeen = now))
        if (id > 0) remote.insertAll(remote.ofFile(twin.id).map { it.copy(id = 0, fileId = id) })
        return id > 0
    }

    /**
     * Photos, videos and sound, and documents, from two places together: the phone's media list, which can be
     * out of date, and the folders themselves. App caches (hidden or marked .nomedia) are not gone into.
     */
    private fun everywhere(): Pair<Set<String>, Set<String>> {
        val media = LinkedHashSet<String>()
        val docs = LinkedHashSet<String>()
        val uri = android.provider.MediaStore.Files.getContentUri("external")
        val type = android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.DATA, type), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0) ?: continue
                    val t = c.getInt(1)
                    if (t == android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE || t == android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) media += path
                    else if (mediaTypeOf(path) == MediaType.DOC) docs += path
                }
            }
        }
        val root = Environment.getExternalStorageDirectory()
        val android = File(root, "Android")
        root.walkTopDown()
            .onEnter { it == root || (it != android && !it.name.startsWith(".") && !File(it, ".nomedia").exists()) }
            .onFail { _, _ -> }
            .filter { it.isFile }
            .forEach { f ->
                when (mediaTypeOf(f.name)) {
                    MediaType.PHOTO, MediaType.VIDEO, MediaType.AUDIO -> media += f.path
                    MediaType.DOC -> docs += f.path
                    MediaType.OTHER -> Unit
                }
            }
        return media to docs
    }

    /** Files of [paths] that no other ticked folder covers. WhatsApp's own go through WhatsApp backup. */
    private suspend fun scanList(folder: SourceFolder, paths: Set<String>, all: List<SourceFolder>, now: Long): Int {
        val covered = all.filter { it.enabled && it.kind in SCANNED_KINDS }.map { File(it.path).absolutePath + "/" }
        val skip = listOf("/Android/media/com.whatsapp", "/Android/data/", "/WhatsApp/", "/WhatsApp Business/", "/Download/FileBox Restore/")
        val known = files.inFolder(folder.id).associateBy { it.relPath }
        val seen = HashSet<String>()
        var found = 0
        for (p in paths) {
            if (covered.any { p.startsWith(it) } || skip.any { p.contains(it) }) continue
            if (p.split('/').any { it.startsWith(".") }) continue
            val f = File(p)
            if (!f.isFile || f.length() <= 0) continue
            val rel = p.removePrefix("/")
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
        if (paths.isNotEmpty()) {
            known.values.filter { it.relPath !in seen && !it.deletedLocally }.forEach { files.update(it.copy(deletedLocally = true)) }
        }
        return found
    }

    private val lock = kotlinx.coroutines.sync.Mutex()

    private companion object {
        /** The storage root again, written differently because paths are unique in the table. */
        const val ALL_DOCS = "/./"
        const val KEY_MOBILE_MIGRATION = "folders_mobile_v1"
        /** Root, so that a gallery file's path works for both phone memory and SD card. */
        const val GALLERY = "/"
    }
}
