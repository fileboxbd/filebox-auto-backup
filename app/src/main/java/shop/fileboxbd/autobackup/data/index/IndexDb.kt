package shop.fileboxbd.autobackup.data.index

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * What is in the Telegram group, read back from the captions (section 6), so the list
 * returns after a reinstall or on a new phone. Kept in its own database file.
 */
@Entity(
    tableName = "remote_file",
    indices = [Index(value = ["sha256", "path", "device_id"], unique = true), Index("kind"), Index("sha256")],
)
data class RemoteFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sha256: String,
    /** file, wa_chat, wa_media, vault, index */
    val kind: String,
    @ColumnInfo(name = "device_id") val deviceId: String,
    val path: String,
    val size: Long,
    val mtime: Long,
    @ColumnInfo(name = "chat_id") val chatId: Long,
    /** Message ids of the parts, in order, comma separated. */
    @ColumnInfo(name = "message_ids") val messageIds: String,
    @ColumnInfo(name = "part_total") val partTotal: Int,
    @ColumnInfo(name = "seen_at") val seenAt: Long,
) {
    fun ids(): List<Long> = messageIds.split(',').mapNotNull { it.trim().toLongOrNull() }
    val complete: Boolean get() = ids().size == partTotal
    val name: String get() = path.substringAfterLast('/')
}

/** One locked paper (section 9). The file itself sits encrypted in the app's own folder. */
@Entity(tableName = "vault_item")
data class VaultItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** nid, passport, deed, certificate, other */
    val category: String,
    /** Expiry as epoch day, or null. */
    @ColumnInfo(name = "expires_on") val expiresOn: Long?,
    val mime: String,
    val size: Long,
    /** Encrypted file in the app's own folder, or null when only in Telegram (new phone). */
    @ColumnInfo(name = "local_path") val localPath: String?,
    @ColumnInfo(name = "chat_id") val chatId: Long,
    @ColumnInfo(name = "message_ids") val messageIds: String,
    /** SHA-256 of the encrypted bytes, as in the caption. */
    @ColumnInfo(name = "cipher_sha") val cipherSha: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

data class KindTotal(val kind: String, val files: Int, val bytes: Long)

@Dao
interface RemoteFileDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(r: RemoteFile): Long

    @Update
    suspend fun update(r: RemoteFile)

    @Query("SELECT * FROM remote_file WHERE sha256 = :sha AND path = :path AND device_id = :dev LIMIT 1")
    suspend fun find(sha: String, path: String, dev: String): RemoteFile?

    @Query("SELECT * FROM remote_file WHERE sha256 = :sha ORDER BY seen_at DESC LIMIT 1")
    suspend fun bySha(sha: String): RemoteFile?

    @Query("SELECT * FROM remote_file WHERE sha256 = :sha")
    suspend fun allOfSha(sha: String): List<RemoteFile>

    @Query("SELECT * FROM remote_file WHERE sha256 = :sha AND path = :path LIMIT 1")
    suspend fun atPath(sha: String, path: String): RemoteFile?

    @Query("SELECT * FROM remote_file WHERE id = :id")
    suspend fun get(id: Long): RemoteFile?

    @Query(
        "SELECT * FROM remote_file WHERE kind IN ('file', 'wa_media') AND (:q = '' OR path LIKE '%' || :q || '%') " +
            "ORDER BY mtime DESC LIMIT :limit",
    )
    fun search(q: String, limit: Int): Flow<List<RemoteFile>>

    @Query("SELECT path FROM remote_file WHERE kind IN ('file', 'wa_media')")
    fun watchPaths(): Flow<List<String>>

    @Query("SELECT * FROM remote_file WHERE kind = :kind ORDER BY mtime DESC")
    suspend fun ofKind(kind: String): List<RemoteFile>

    @Query("SELECT kind, COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM remote_file GROUP BY kind")
    suspend fun totals(): List<KindTotal>

    @Query("SELECT COUNT(*) FROM remote_file")
    suspend fun count(): Int

    @Query("SELECT DISTINCT device_id FROM remote_file")
    suspend fun devices(): List<String>

    @Query("DELETE FROM remote_file")
    suspend fun clear()

    @Query("DELETE FROM remote_file WHERE sha256 = :sha")
    suspend fun forgetSha(sha: String)

    @Query("DELETE FROM remote_file WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM remote_file WHERE kind = 'file' AND device_id != :dev LIMIT 1")
    suspend fun anyFromOther(dev: String): RemoteFile?
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_item ORDER BY created_at DESC")
    fun watch(): Flow<List<VaultItem>>

    @Query("SELECT * FROM vault_item ORDER BY created_at DESC")
    suspend fun all(): List<VaultItem>

    @Query("SELECT * FROM vault_item WHERE id = :id")
    suspend fun get(id: Long): VaultItem?

    @Query("SELECT * FROM vault_item WHERE cipher_sha = :sha LIMIT 1")
    suspend fun byCipherSha(sha: String): VaultItem?

    @Insert
    suspend fun insert(v: VaultItem): Long

    @Update
    suspend fun update(v: VaultItem)

    @Query("DELETE FROM vault_item WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [RemoteFile::class, VaultItem::class], version = 1, exportSchema = false)
abstract class IndexDb : RoomDatabase() {
    abstract fun remoteFiles(): RemoteFileDao
    abstract fun vault(): VaultDao
}
