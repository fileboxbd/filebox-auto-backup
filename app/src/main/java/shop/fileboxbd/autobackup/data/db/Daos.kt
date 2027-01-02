package shop.fileboxbd.autobackup.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM source_folder ORDER BY id")
    suspend fun all(): List<SourceFolder>

    @Query("SELECT * FROM source_folder ORDER BY id")
    fun watch(): Flow<List<SourceFolder>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(f: SourceFolder): Long

    @Update
    suspend fun update(f: SourceFolder)

    @Query("SELECT * FROM source_folder WHERE id = :id")
    suspend fun get(id: Long): SourceFolder?

    @Query("UPDATE source_folder SET last_run = :at WHERE id = :id")
    suspend fun ran(id: Long, at: Long)

    @Query("DELETE FROM source_folder WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM local_file WHERE folder_id = :id")
    suspend fun forgetFiles(id: Long)
}

data class KindCount(val kind: String, val count: Int)

data class PathState(val path: String, val state: String, val size: Long)

data class Totals(val files: Int, val bytes: Long)

data class FolderState(@androidx.room.ColumnInfo(name = "folder_id") val folderId: Long, val total: Int, val up: Int)

/** A file on the phone with the folder it is in. */
data class PhoneFile(
    val id: Long,
    val base: String,
    @androidx.room.ColumnInfo(name = "rel_path") val relPath: String,
    val size: Long,
    val mtime: Long,
    val state: String,
    val sha256: String?,
) {
    val file: java.io.File get() = java.io.File(base, relPath)
}

@Dao
interface FileDao {
    @Query("SELECT * FROM local_file WHERE folder_id = :folderId")
    suspend fun inFolder(folderId: Long): List<LocalFile>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(f: LocalFile): Long

    @Update
    suspend fun update(f: LocalFile)

    @Query("SELECT * FROM local_file WHERE id = :id")
    suspend fun get(id: Long): LocalFile?

    /** A file already in Telegram, by its full path, if it did not change since. */
    @Query("SELECT * FROM local_file WHERE rel_path = :path AND size = :size AND mtime = :mtime AND state = 'VERIFIED' AND sha256 IS NOT NULL LIMIT 1")
    suspend fun uploadedAt(path: String, size: Long, mtime: Long): LocalFile?

    /** Files waiting to go up, oldest first. Retry waits are skipped until their time. */
    @Query(
        "SELECT local_file.* FROM local_file JOIN source_folder ON source_folder.id = local_file.folder_id " +
            "WHERE source_folder.enabled = 1 AND local_file.deleted_locally = 0 AND " +
            "(local_file.state IN ('FOUND','HASHED','QUEUED','UPLOADING','CHANGED') OR " +
            "(local_file.state IN ('RETRY_WAIT', 'STUCK') AND local_file.next_try_at <= :now)) " +
            "ORDER BY local_file.mtime DESC LIMIT :limit",
    )
    suspend fun pending(now: Long, limit: Int): List<LocalFile>

    @Query(
        "SELECT COUNT(*) AS files, COALESCE(SUM(local_file.size), 0) AS bytes FROM local_file " +
            "JOIN source_folder ON source_folder.id = local_file.folder_id " +
            "WHERE source_folder.enabled = 1 AND local_file.deleted_locally = 0 AND local_file.state NOT IN ('VERIFIED', 'SKIPPED')",
    )
    fun watchPending(): Flow<Totals>

    @Query(
        "SELECT COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM local_file WHERE state = 'VERIFIED'",
    )
    fun watchSafe(): Flow<Totals>

    @Query(
        "SELECT source_folder.kind AS kind, COUNT(*) AS count FROM local_file " +
            "JOIN source_folder ON source_folder.id = local_file.folder_id " +
            "WHERE local_file.state = 'VERIFIED' GROUP BY source_folder.kind",
    )
    fun watchByKind(): Flow<List<KindCount>>

    /** Every file of the ticked folders still on the phone, for the "how many are left" count. */
    @Query(
        "SELECT local_file.rel_path AS path, local_file.state AS state, local_file.size AS size FROM local_file " +
            "JOIN source_folder ON source_folder.id = local_file.folder_id " +
            "WHERE source_folder.enabled = 1 AND local_file.deleted_locally = 0",
    )
    fun watchOnPhone(): Flow<List<PathState>>

    @Query(
        "SELECT folder_id, COUNT(*) AS total, SUM(CASE WHEN state = 'VERIFIED' THEN 1 ELSE 0 END) AS up FROM local_file " +
            "WHERE deleted_locally = 0 AND state != 'SKIPPED' GROUP BY folder_id",
    )
    fun watchFolders(): Flow<List<FolderState>>

    /** Still on the phone but not in Telegram yet, newest first. */
    @Query(
        "SELECT local_file.id, source_folder.path AS base, rel_path, size, mtime, state, sha256 FROM local_file " +
            "JOIN source_folder ON source_folder.id = local_file.folder_id WHERE source_folder.enabled = 1 AND " +
            "deleted_locally = 0 AND state NOT IN ('VERIFIED', 'SKIPPED') ORDER BY mtime DESC LIMIT :limit",
    )
    fun watchWaiting(limit: Int): Flow<List<PhoneFile>>

    @Query(
        "SELECT local_file.id, source_folder.path AS base, rel_path, size, mtime, state, sha256 FROM local_file " +
            "JOIN source_folder ON source_folder.id = local_file.folder_id WHERE deleted_locally = 0 AND source_folder.kind != 'wa_chat'",
    )
    suspend fun onPhone(): List<PhoneFile>

    @Query("SELECT COALESCE(SUM(size), 0) FROM local_file WHERE state = 'VERIFIED' AND deleted_locally = 0")
    fun watchSafeOnPhone(): Flow<Long>

    /** The person took this one out of the queue. */
    @Query("UPDATE local_file SET state = 'SKIPPED' WHERE id = :id AND state != 'VERIFIED'")
    suspend fun skip(id: Long)

    @Query("UPDATE local_file SET deleted_locally = 1 WHERE id = :id")
    suspend fun goneFromPhone(id: Long)

    /** Out of the recycle bin again: what is still in Telegram counts as safe. */
    @Query("UPDATE local_file SET state = 'VERIFIED' WHERE sha256 = :sha AND state = 'SKIPPED'")
    suspend fun unskip(sha: String)

    @Query("UPDATE local_file SET state = 'SKIPPED' WHERE id = :id")
    suspend fun skipVerified(id: Long)

    @Query("SELECT * FROM local_file WHERE state = 'VERIFIED' AND sha256 IS NOT NULL")
    suspend fun allVerified(): List<LocalFile>

    @Query("SELECT COUNT(*) FROM local_file WHERE state = 'RETRY_WAIT' AND deleted_locally = 0")
    suspend fun waitingRetry(): Int

    @Query("SELECT * FROM local_file WHERE state = 'STUCK' ORDER BY mtime DESC LIMIT 50")
    fun watchStuck(): Flow<List<LocalFile>>

    @Query("SELECT MAX(last_seen) FROM local_file WHERE state = 'VERIFIED'")
    suspend fun lastVerifiedAt(): Long?

    @Query("SELECT state AS kind, COUNT(*) AS count FROM local_file WHERE deleted_locally = 0 GROUP BY state")
    fun watchStates(): Flow<List<KindCount>>

    @Query("SELECT * FROM local_file WHERE state = 'VERIFIED' ORDER BY last_seen DESC LIMIT :limit")
    fun watchRecent(limit: Int): Flow<List<LocalFile>>

    @Query("SELECT * FROM local_file WHERE state IN ('STUCK','RETRY_WAIT') AND deleted_locally = 0 ORDER BY mtime DESC LIMIT 50")
    fun watchProblems(): Flow<List<LocalFile>>

    @Query("UPDATE local_file SET state = 'FOUND', attempts = 0, next_try_at = 0, last_error = NULL WHERE state IN ('STUCK','RETRY_WAIT')")
    suspend fun retryProblems()

    @Query("SELECT * FROM local_file WHERE state = 'VERIFIED' AND deleted_locally = 0 AND sha256 IS NOT NULL ORDER BY RANDOM() LIMIT :n")
    suspend fun randomVerified(n: Int): List<LocalFile>

    @Query("SELECT * FROM local_file WHERE sha256 = :sha LIMIT 1")
    suspend fun bySha(sha: String): LocalFile?

    @Query("SELECT * FROM local_file WHERE sha256 = :sha")
    suspend fun allBySha(sha: String): List<LocalFile>

    @Query("SELECT * FROM local_file WHERE sha256 IS NULL AND deleted_locally = 0")
    suspend fun unhashed(): List<LocalFile>

    @Query("SELECT COUNT(*) FROM local_file")
    suspend fun count(): Int

    /** Old enough to free: verified, still on the phone, not a WhatsApp chat file (section 9). */
    @Query(
        "SELECT local_file.* FROM local_file JOIN source_folder ON source_folder.id = local_file.folder_id " +
            "WHERE local_file.state = 'VERIFIED' AND local_file.deleted_locally = 0 AND source_folder.kind != 'wa_chat' " +
            "AND local_file.mtime < :before ORDER BY local_file.size DESC LIMIT 3000",
    )
    suspend fun freeable(before: Long): List<LocalFile>

    @Query(
        "SELECT local_file.* FROM local_file WHERE state = 'VERIFIED' AND deleted_locally = 0 AND " +
            "NOT EXISTS (SELECT 1 FROM remote_copy WHERE remote_copy.file_id = local_file.id AND remote_copy.target = 'sd') " +
            "ORDER BY mtime DESC LIMIT :limit",
    )
    suspend fun withoutSecondCopy(limit: Int): List<LocalFile>
}

@Dao
interface RemoteDao {
    @Insert
    suspend fun insertAll(r: List<RemoteCopy>)

    /** Same SHA-256 already in the group: only a new reference is added (section 6). */
    @Query("SELECT * FROM remote_copy WHERE sha256 = :sha AND target = 'tg_main' ORDER BY part_no")
    suspend fun bySha(sha: String): List<RemoteCopy>

    @Query("DELETE FROM remote_copy WHERE target = 'tg_main'")
    suspend fun forgetMain()

    @Query("SELECT * FROM remote_copy WHERE file_id = :fileId ORDER BY target, part_no")
    suspend fun ofFile(fileId: Long): List<RemoteCopy>

    @Query("DELETE FROM remote_copy WHERE file_id = :fileId")
    suspend fun forgetFile(fileId: Long)

    @Query("DELETE FROM remote_copy WHERE sha256 = :sha AND target = 'tg_main'")
    suspend fun forgetMainSha(sha: String)

    @Query("SELECT COUNT(DISTINCT file_id) FROM remote_copy WHERE target = :target")
    fun watchCount(target: String): Flow<Int>

    @Query("SELECT COUNT(DISTINCT file_id) FROM remote_copy WHERE target = :target")
    suspend fun count(target: String): Int
}

@Dao
interface UsageDao {
    @Query("SELECT * FROM data_usage WHERE date = :date")
    suspend fun get(date: String): DataUsage?

    @Query("SELECT * FROM data_usage WHERE date >= :from")
    fun watchFrom(from: String): Flow<List<DataUsage>>

    @Query("SELECT * FROM data_usage WHERE date = :date")
    fun watch(date: String): Flow<DataUsage?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(u: DataUsage)
}
