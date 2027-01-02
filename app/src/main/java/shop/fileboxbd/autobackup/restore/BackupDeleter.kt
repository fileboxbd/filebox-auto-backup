package shop.fileboxbd.autobackup.restore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.telegram.TdClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Deletes a file's copy from the Telegram group, only when the person asks (owner, 30 Dec).
 * A copy that stays on the phone is marked so it is not sent again.
 */
@Singleton
class BackupDeleter @Inject constructor(
    private val td: TdClient,
    private val remoteFiles: RemoteFileDao,
    private val files: FileDao,
    private val folders: shop.fileboxbd.autobackup.data.db.FolderDao,
    private val remote: RemoteDao,
) {
    /** Returns how many were removed from the backup. */
    suspend fun delete(items: List<RemoteFile>): Int = withContext(Dispatchers.IO) {
        var n = 0
        val going = items.map { it.id }.toSet()
        val paths = folders.all().associate { it.id to it.path }
        for ((sha, group) in items.groupBy { it.sha256 }) {
            // The same content listed at another path uses the same messages: keep them then.
            val keep = remoteFiles.allOfSha(sha).any { it.id !in going }
            if (!keep) {
                val sent = runCatching {
                    for ((chatId, rows) in group.groupBy { it.chatId }) {
                        for (chunk in rows.flatMap { it.ids() }.distinct().chunked(100)) td.send(TdApi.DeleteMessages(chatId, chunk.toLongArray(), true))
                    }
                }
                if (sent.isFailure) continue // still in Telegram, so still in the list
                remote.forgetMainSha(sha)
            }
            for (f in files.allBySha(sha)) {
                val full = java.io.File(paths[f.folderId] ?: "/", f.relPath).path
                if (!keep || group.any { full.endsWith("/" + it.path) }) files.update(f.copy(state = FileState.SKIPPED, lastError = null))
            }
            group.forEach { remoteFiles.deleteById(it.id) }
            n += group.size
        }
        n
    }

}
