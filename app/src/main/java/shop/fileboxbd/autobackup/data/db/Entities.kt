package shop.fileboxbd.autobackup.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Tables from section 5. WhatsApp snapshots keep their JSON manifests for now (stage 2). */

@Entity(tableName = "source_folder", indices = [Index(value = ["path"], unique = true)])
data class SourceFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** camera, wa_chat, wa_media, screenshot, document, download, custom */
    val kind: String,
    val path: String,
    val enabled: Boolean,
    /** "wifi" for Wi-Fi only, "any" to allow the mobile data budget. */
    val rule: String,
)

object FileState {
    const val FOUND = "FOUND"
    const val HASHED = "HASHED"
    const val QUEUED = "QUEUED"
    const val UPLOADING = "UPLOADING"
    const val UPLOADED = "UPLOADED"
    const val VERIFIED = "VERIFIED"
    const val RETRY_WAIT = "RETRY_WAIT"
    const val STUCK = "STUCK"
    const val CHANGED = "CHANGED"
    /** The person deleted its backup but kept the file: it is not sent again unless it changes. */
    const val SKIPPED = "SKIPPED"
}

@Entity(
    tableName = "local_file",
    indices = [Index(value = ["folder_id", "rel_path"], unique = true), Index("state"), Index("sha256")],
)
data class LocalFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @androidx.room.ColumnInfo(name = "folder_id") val folderId: Long,
    @androidx.room.ColumnInfo(name = "rel_path") val relPath: String,
    val size: Long,
    val mtime: Long,
    val sha256: String?,
    val state: String,
    @androidx.room.ColumnInfo(name = "last_seen") val lastSeen: Long,
    @androidx.room.ColumnInfo(name = "deleted_locally") val deletedLocally: Boolean = false,
    val attempts: Int = 0,
    @androidx.room.ColumnInfo(name = "next_try_at") val nextTryAt: Long = 0,
    @androidx.room.ColumnInfo(name = "last_error") val lastError: String? = null,
)

@Entity(tableName = "remote_copy", indices = [Index("file_id"), Index("sha256")])
data class RemoteCopy(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @androidx.room.ColumnInfo(name = "file_id") val fileId: Long,
    val sha256: String,
    /** tg_main, sd, tg_second */
    val target: String,
    @androidx.room.ColumnInfo(name = "chat_id") val chatId: Long,
    @androidx.room.ColumnInfo(name = "message_id") val messageId: Long,
    @androidx.room.ColumnInfo(name = "part_no") val partNo: Int,
    @androidx.room.ColumnInfo(name = "part_total") val partTotal: Int,
    @androidx.room.ColumnInfo(name = "remote_size") val remoteSize: Long,
    @androidx.room.ColumnInfo(name = "verified_at") val verifiedAt: Long,
    /** size or sha256 */
    @androidx.room.ColumnInfo(name = "verify_kind") val verifyKind: String,
)

@Entity(tableName = "data_usage")
data class DataUsage(
    /** yyyy-MM-dd in the phone's time zone */
    @PrimaryKey val date: String,
    @androidx.room.ColumnInfo(name = "metered_bytes") val meteredBytes: Long,
    @androidx.room.ColumnInfo(name = "wifi_bytes") val wifiBytes: Long,
)
