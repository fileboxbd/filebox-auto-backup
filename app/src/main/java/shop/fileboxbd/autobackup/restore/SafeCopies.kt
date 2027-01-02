package shop.fileboxbd.autobackup.restore

import android.content.Context
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.LocalFile
import shop.fileboxbd.autobackup.data.db.RemoteCopy
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.scan.Hasher
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.NoSpaceException
import shop.fileboxbd.autobackup.telegram.TransferDirs
import shop.fileboxbd.autobackup.telegram.TransferProgress
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** One box on the proof screen (02). */
enum class CellState { WAITING, CHECKING, OK, BAD, SKIPPED }

data class ProofCell(val name: String, val state: CellState)

data class ProofSummary(val at: Long, val checked: Int, val ok: Int, val bad: Int)

/**
 * Restore test (section 9): downloads random safe files and compares SHA-256.
 * A file that does not match goes back in the queue and is sent again.
 */
@Singleton
class ProofRunner @Inject constructor(
    private val files: FileDao,
    private val remote: RemoteDao,
    private val remoteFiles: RemoteFileDao,
    private val downloader: Downloader,
    private val dirs: TransferDirs,
    private val kv: KeyValueStore,
) {
    private val _cells = MutableStateFlow<List<ProofCell>>(emptyList())
    val cells: StateFlow<List<ProofCell>> = _cells.asStateFlow()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    suspend fun last(): ProofSummary? {
        val at = kv.getLong(K_AT) ?: return null
        return ProofSummary(at, kv.getLong(K_CHECKED)?.toInt() ?: 0, kv.getLong(K_OK)?.toInt() ?: 0, kv.getLong(K_BAD)?.toInt() ?: 0)
    }

    suspend fun run(n: Int = 20): ProofSummary = withContext(Dispatchers.IO) {
        if (_running.value) return@withContext last() ?: ProofSummary(0, 0, 0, 0)
        _running.value = true
        try {
            val picked = files.randomVerified(n)
            val cells = picked.map { ProofCell(it.relPath.substringAfterLast('/'), CellState.WAITING) }.toMutableList()
            _cells.value = cells.toList()
            var ok = 0
            var bad = 0
            val dir = File(dirs.cache, "proof").apply { mkdirs() }
            for ((i, f) in picked.withIndex()) {
                cells[i] = cells[i].copy(state = CellState.CHECKING)
                _cells.value = cells.toList()
                val parts = remote.ofFile(f.id).filter { it.target == "tg_main" }.sortedBy { it.partNo }.distinctBy { it.partNo }
                val state = if (parts.isEmpty() || parts.size != parts.first().partTotal) {
                    CellState.SKIPPED
                } else {
                    val out = File(dir, "p$i.bin")
                    try {
                        val r = downloader.download(parts.first().chatId, parts.map { it.messageId }, out)
                        if (r.sha256 == f.sha256) CellState.OK else CellState.BAD
                    } catch (e: NoSpaceException) {
                        CellState.SKIPPED
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CellState.SKIPPED
                    } finally {
                        out.delete()
                    }
                }
                if (state == CellState.OK) ok++
                if (state == CellState.BAD) {
                    bad++
                    sendAgain(f)
                }
                cells[i] = cells[i].copy(state = state)
                _cells.value = cells.toList()
            }
            val s = ProofSummary(System.currentTimeMillis(), ok + bad, ok, bad)
            kv.putLong(K_AT, s.at)
            kv.putLong(K_CHECKED, s.checked.toLong())
            kv.putLong(K_OK, s.ok.toLong())
            kv.putLong(K_BAD, s.bad.toLong())
            s
        } finally {
            _running.value = false
        }
    }

    /** The copy in Telegram did not match: forget it here (it is never deleted there) and upload again. */
    private suspend fun sendAgain(f: LocalFile) {
        f.sha256?.let { remoteFiles.forgetSha(it) }
        remote.forgetFile(f.id)
        files.update(f.copy(state = FileState.FOUND, sha256 = null, attempts = 0, lastError = "proof"))
    }

    private companion object {
        const val K_AT = "proof_at"
        const val K_CHECKED = "proof_checked"
        const val K_OK = "proof_ok"
        const val K_BAD = "proof_bad"
    }
}

/**
 * Second copy on an SD card (section 9). The person picks a folder on the card once;
 * every safe file is copied there and read back to check SHA-256.
 */
@Singleton
class SecondCopy @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val files: FileDao,
    private val folders: FolderDao,
    private val remote: RemoteDao,
    private val kv: KeyValueStore,
) {
    suspend fun tree(): Uri? = kv.getString(KEY)?.let(Uri::parse)

    /** False when the folder is on the phone's own memory, which is no second place. */
    fun isRemovable(uri: Uri): Boolean = runCatching {
        !DocumentsContract.getTreeDocumentId(uri).startsWith("primary:")
    }.getOrDefault(false)

    suspend fun setTree(uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        kv.putString(KEY, uri.toString())
    }

    suspend fun clear() = kv.remove(KEY)

    /** Copies up to [limit] files. Returns how many were copied and checked. */
    suspend fun run(deadline: Long, limit: Int = 300): Int = withContext(Dispatchers.IO) {
        val uri = tree() ?: return@withContext 0
        val tree = DocumentFile.fromTreeUri(ctx, uri) ?: return@withContext 0
        if (!tree.canWrite()) return@withContext 0
        val root = tree.findFile(ROOT) ?: tree.createDirectory(ROOT) ?: return@withContext 0
        val byId = folders.all().associateBy { it.id }
        var n = 0
        for (f in files.withoutSecondCopy(limit)) {
            if (System.currentTimeMillis() > deadline) break
            val folder = byId[f.folderId] ?: continue
            val src = File(folder.path, f.relPath)
            if (!src.isFile || f.sha256 == null) continue
            try {
                var dir: DocumentFile = root
                for (seg in listOf(folder.kind) + f.relPath.split('/').dropLast(1)) {
                    dir = dir.findFile(seg)?.takeIf { it.isDirectory } ?: dir.createDirectory(seg) ?: error("no dir")
                }
                val name = src.name
                dir.findFile(name)?.delete()
                val doc = dir.createFile("application/octet-stream", name) ?: error("no file")
                ctx.contentResolver.openOutputStream(doc.uri, "w")!!.use { os -> src.inputStream().use { it.copyTo(os, 1 shl 20) } }
                val back = ctx.contentResolver.openInputStream(doc.uri)!!.use { Hasher.sha256(it) }
                if (back != f.sha256) {
                    doc.delete()
                    continue
                }
                remote.insertAll(
                    listOf(
                        RemoteCopy(fileId = f.id, sha256 = back, target = "sd", chatId = 0, messageId = 0, partNo = 1, partTotal = 1, remoteSize = src.length(), verifiedAt = System.currentTimeMillis(), verifyKind = "sha256"),
                    ),
                )
                n++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Card full or removed: try again next time.
                break
            }
        }
        n
    }

    private companion object {
        const val KEY = "second_copy_tree"
        const val ROOT = "FileBox Backup"
    }
}

/** File [at] of [total] is coming down. */
data class RestoreStep(val at: Int, val total: Int, val name: String)

/**
 * Brings files back to their old place on a new phone (section 9, screen 12).
 * Never writes over a file that is already there.
 */
@Singleton
class RestoreAll @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val remoteFiles: RemoteFileDao,
    private val downloader: Downloader,
    private val kv: KeyValueStore,
) {
    private val _status = MutableStateFlow<RestoreStep?>(null)
    val status: StateFlow<RestoreStep?> = _status.asStateFlow()

    fun storage(): File = Environment.getExternalStorageDirectory()

    fun target(r: RemoteFile, storage: File = storage()): File? = safeTarget(r.path, storage)

    fun isFirstPhase(r: RemoteFile, now: Long = System.currentTimeMillis()): Boolean {
        return r.mtime * 1000 > now - 30L * 24 * 3600 * 1000 || mediaTypeOf(r.path) == MediaType.DOC
    }

    suspend fun pending(firstPhase: Boolean): List<RemoteFile> =
        remoteFiles.ofKind("file").filter { it.complete && it.trashedAt == 0L && !it.path.startsWith("Apps/") && (!firstPhase || isFirstPhase(it)) && wanted(it) }
            .filter { t -> target(t)?.exists() == false }

    private suspend fun wanted(r: RemoteFile) = kv.getLong(if (sourceOfPath(r.path) == Source.DOCUMENT) K_DOCS else K_GALLERY) != 0L

    suspend fun choose(gallery: Boolean, docs: Boolean) {
        kv.putLong(K_GALLERY, if (gallery) 1 else 0)
        kv.putLong(K_DOCS, if (docs) 1 else 0)
    }

    suspend fun run(firstPhase: Boolean, deadline: Long): Int = withContext(Dispatchers.IO) {
        val list = pending(firstPhase)
        var n = 0
        for ((i, r) in list.withIndex()) {
            if (System.currentTimeMillis() > deadline) break
            val t = target(r) ?: continue
            if (t.exists()) continue
            _status.value = RestoreStep(i, list.size, r.name)
            val tmp = File(t.parentFile, ".fb-" + t.name + ".part")
            try {
                val res = downloader.download(r.chatId, r.ids(), tmp)
                if (res.sha256 == r.sha256 && !t.exists() && tmp.renameTo(t)) {
                    if (r.mtime > 0) t.setLastModified(r.mtime * 1000)
                    android.media.MediaScannerConnection.scanFile(ctx, arrayOf(t.path), null, null)
                    n++
                } else {
                    tmp.delete()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                tmp.delete()
                throw e
            } catch (e: NoSpaceException) {
                tmp.delete()
                break
            } catch (e: Exception) {
                tmp.delete()
            }
        }
        kv.putLong(if (firstPhase) K_FIRST else K_ALL, System.currentTimeMillis())
        _status.value = null
        n
    }

    private companion object {
        const val K_GALLERY = "restore_gallery"
        const val K_DOCS = "restore_docs"
        const val K_FIRST = "restore_first_done"
        const val K_ALL = "restore_all_done"
    }
}

/** Safe place for a caption path, or null when it is odd (shortened, outside storage, in app folders). */
fun safeTarget(p: String, storage: File): File? {
    if (p.isEmpty() || p.startsWith("…") || p.startsWith("/") || p.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
    if (p.startsWith("Android/data") || p.startsWith("Android/obb")) return null
    val f = File(storage, p)
    return if (f.canonicalPath.startsWith(storage.canonicalPath + File.separator)) f else null
}

/** Download of one file from the files screen (04) into Download/FileBox Restore. */
@Singleton
class FileFetch @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val downloader: Downloader,
) {
    /** A copy only for looking at, in the app's own cache; nothing is added to the phone's folders. */
    suspend fun view(r: RemoteFile, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val root = File(ctx.cacheDir, "doc-view")
        val out = File(root, r.sha256.take(16) + "/" + r.name)
        if (out.isFile && out.length() == r.size) return@withContext out
        if (root.walkTopDown().filter { it.isFile }.sumOf { it.length() } > VIEW_CACHE) root.deleteRecursively()
        val res = try {
            downloader.download(r.chatId, r.ids(), out) { p ->
                if (p is TransferProgress.Receiving && p.total > 0) onProgress(((p.part - 1) + p.done.toFloat() / p.total) / p.parts)
            }
        } catch (e: Exception) {
            out.delete()
            throw e
        }
        if (res.sha256 != r.sha256) {
            out.delete()
            error("mismatch")
        }
        out
    }

    private companion object {
        const val VIEW_CACHE = 200L * 1024 * 1024
    }

    suspend fun fetch(r: RemoteFile, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FileBox Restore").apply { mkdirs() }
        var out = File(dir, r.name)
        var k = 1
        while (out.exists()) {
            out = File(dir, r.name.substringBeforeLast('.') + " ($k)" + (r.name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }))
            k++
        }
        val res = downloader.download(r.chatId, r.ids(), out) { p ->
            when (p) {
                is TransferProgress.Receiving -> if (p.total > 0) onProgress(((p.part - 1) + p.done.toFloat() / p.total) / p.parts)
                else -> Unit
            }
        }
        if (res.sha256 != r.sha256) {
            out.delete()
            error("mismatch")
        }
        if (r.mtime > 0) out.setLastModified(r.mtime * 1000)
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(out.absolutePath), null, null)
        out
    }
}
