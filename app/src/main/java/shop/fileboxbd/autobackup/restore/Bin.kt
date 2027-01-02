package shop.fileboxbd.autobackup.restore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.index.MetaSync
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The recycle bin: a deleted backup waits 30 days in Telegram before it is really removed. */
@Singleton
class Bin @Inject constructor(
    private val remote: RemoteFileDao,
    private val files: FileDao,
    private val folders: FolderDao,
    private val deleter: BackupDeleter,
    private val meta: MetaSync,
) {
    val items = remote.watchBin()

    /** Into the bin. A copy that stays on the phone is not sent again. */
    suspend fun put(items: List<RemoteFile>, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        items.map { it.id }.chunked(500).forEach { remote.setTrashed(it, now) }
        val base = folders.all().associate { it.id to it.path }
        for (r in items) for (f in files.allBySha(r.sha256)) {
            if (File(base[f.folderId] ?: "/", f.relPath).path.endsWith("/" + r.path)) files.skipVerified(f.id)
        }
        meta.changed()
    }

    suspend fun takeOut(items: List<RemoteFile>) = withContext(Dispatchers.IO) {
        items.map { it.id }.chunked(500).forEach { remote.setTrashed(it, 0) }
        items.forEach { files.unskip(it.sha256) }
        meta.changed()
    }

    /** Really gone from Telegram. Returns how many went. */
    suspend fun empty(items: List<RemoteFile>): Int = deleter.delete(items).also { if (it > 0) meta.changed() }

    suspend fun purgeOld(now: Long = System.currentTimeMillis()): Int = empty(remote.binOlderThan(now - DAYS * DAY))

    companion object {
        const val DAYS = 30L
        const val DAY = 24L * 3600 * 1000
        fun daysLeft(trashedAt: Long, now: Long = System.currentTimeMillis()): Long =
            (DAYS - (now - trashedAt) / DAY).coerceIn(0, DAYS)
    }
}
