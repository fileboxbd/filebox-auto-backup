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
    private val remote: RemoteDao,
) {
    /** Returns how many were removed from the backup. */
    suspend fun delete(items: List<RemoteFile>): Int = withContext(Dispatchers.IO) {
        var n = 0
        for ((chatId, group) in items.groupBy { it.chatId }) {
            val ids = group.flatMap { it.ids() }.distinct()
            for (chunk in ids.chunked(100)) {
                if (runCatching { td.send(TdApi.DeleteMessages(chatId, chunk.toLongArray(), true)) }.isFailure) continue
            }
            for (r in group) {
                remoteFiles.deleteById(r.id)
                // Another row of the same content in the group was sent once; it is gone with this one.
                remote.forgetMainSha(r.sha256)
                for (f in files.allBySha(r.sha256)) {
                    files.update(f.copy(state = FileState.SKIPPED, lastError = null))
                }
                n++
            }
        }
        n
    }

}
