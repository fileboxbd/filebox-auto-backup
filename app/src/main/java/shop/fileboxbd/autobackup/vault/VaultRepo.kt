package shop.fileboxbd.autobackup.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONObject
import shop.fileboxbd.autobackup.core.crypto.VaultCrypto
import shop.fileboxbd.autobackup.core.crypto.VaultKeyStore
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.data.index.VaultDao
import shop.fileboxbd.autobackup.data.index.VaultItem
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.FileSource
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.TdClient
import shop.fileboxbd.autobackup.telegram.Uploader
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class TooBigException : Exception("too big")

val VAULT_CATEGORIES = listOf(
    "nid" to "NID ও জন্ম নিবন্ধন",
    "passport" to "পাসপোর্ট ও ভিসা",
    "deed" to "জমির দলিল",
    "certificate" to "সার্টিফিকেট",
    "other" to "অন্যান্য",
)

fun categoryLabel(c: String) = VAULT_CATEGORIES.firstOrNull { it.first == c }?.second ?: "অন্যান্য"

/**
 * Locked papers (section 9). Every file is encrypted here before upload; its name, type and
 * expiry also travel encrypted inside the caption, so Telegram sees only locked bytes.
 */
@Singleton
class VaultRepo @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val dao: VaultDao,
    private val remoteFiles: RemoteFileDao,
    private val keys: VaultKeyStore,
    private val uploader: Uploader,
    private val downloader: Downloader,
    private val groups: GroupRepo,
    private val td: TdClient,
    private val kv: KeyValueStore,
) {
    val items = dao.watch()
    private val folder get() = File(ctx.filesDir, "vault").apply { mkdirs() }

    fun isSetUp(): Boolean = keys.has()

    /** First step of setup: a new key and its recovery code. Nothing is saved until [confirm]. */
    fun newKey(): Pair<ByteArray, String> = VaultCrypto.newKey().let { it to VaultCrypto.recoveryCode(it) }

    fun confirm(key: ByteArray) = keys.save(key)

    /** New phone: the typed recovery key unlocks the papers that are already in Telegram. */
    suspend fun restore(code: String): Boolean {
        val key = VaultCrypto.parseRecovery(code) ?: return false
        // A right-looking key of another vault must not replace the one these papers are locked with.
        val mine = runCatching { keys.load() }.getOrNull()
        if (mine != null) return mine.contentEquals(key)
        val there = remoteFiles.ofKind("vault").filter { it.complete }
        if (there.isNotEmpty() && there.none { open(key, it.path) != null }) return false
        keys.save(key)
        importFromIndex()
        return true
    }

    private fun open(key: ByteArray, path: String): JSONObject? = runCatching {
        val sealed = Base64.decode(path.removePrefix("vault/"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        JSONObject(String(VaultCrypto.decrypt(key, sealed)))
    }.getOrNull()

    /** Locked papers in the group, readable here or not. */
    suspend fun inTelegram(): Int = remoteFiles.ofKind("vault").size

    private fun key(): ByteArray = keys.load() ?: error("vault not set up")

    suspend fun add(uri: Uri, title: String, category: String, expiresOn: Long?): VaultItem = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val size = cr.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else -1L } ?: -1L
        if (size > MAX_BYTES) throw TooBigException()
        val enc = File(folder, UUID.randomUUID().toString() + ".fbv")
        try {
            cr.openInputStream(uri)!!.use { input -> enc.outputStream().use { VaultCrypto.encrypt(key(), input, it) } }
            if (enc.length() > MAX_BYTES + 64) throw TooBigException()
            val meta = JSONObject().put("t", title.take(60)).put("c", category).put("m", mime).put("s", size)
            if (expiresOn != null) meta.put("e", expiresOn)
            val sealed = Base64.encodeToString(VaultCrypto.encryptBytes(key(), meta.toString().toByteArray()), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val chatId = groups.ensureGroup().chatId
            val dev = kv.getString("device_id") ?: UUID.randomUUID().toString().take(8).also { kv.putString("device_id", it) }
            val r = uploader.upload(FileSource(enc), "vault/$sealed", "vault", dev, chatId)
            if (!r.verified) error("size check failed")
            val item = VaultItem(
                title = title.take(60), category = category, expiresOn = expiresOn, mime = mime,
                size = if (size >= 0) size else 0, localPath = enc.absolutePath, chatId = chatId,
                messageIds = r.parts.sortedBy { it.partNo }.joinToString(",") { it.messageId.toString() },
                cipherSha = r.sha256, createdAt = System.currentTimeMillis(),
            )
            item.copy(id = dao.insert(item))
        } catch (e: Exception) {
            enc.delete()
            throw e
        }
    }

    /** Opens a paper into memory only. Fetches it from Telegram first on a new phone. */
    suspend fun open(item: VaultItem): ByteArray = withContext(Dispatchers.IO) {
        var local = item.localPath?.let(::File)?.takeIf { it.isFile }
        if (local == null) {
            val out = File(folder, UUID.randomUUID().toString() + ".fbv")
            val ids = item.messageIds.split(',').mapNotNull { it.toLongOrNull() }
            val res = downloader.download(item.chatId, ids, out)
            if (res.sha256 != item.cipherSha) {
                out.delete()
                error("mismatch")
            }
            dao.update(item.copy(localPath = out.absolutePath))
            local = out
        }
        VaultCrypto.decrypt(key(), local.readBytes())
    }

    suspend fun update(item: VaultItem) = dao.update(item)

    /** Removes a paper from this phone and from the Telegram group, after the person said yes. */
    suspend fun delete(item: VaultItem) = withContext(Dispatchers.IO) {
        val ids = item.messageIds.split(',').mapNotNull { it.toLongOrNull() }.toLongArray()
        if (ids.isNotEmpty()) td.send(TdApi.DeleteMessages(item.chatId, ids, true))
        remoteFiles.forgetSha(item.cipherSha)
        item.localPath?.let { File(it).delete() }
        dao.delete(item.id)
    }

    /** Papers in the group list that this phone does not know yet (needs the key). */
    suspend fun importFromIndex(): Int = withContext(Dispatchers.IO) {
        val key = keys.load() ?: return@withContext 0
        var n = 0
        for (r in remoteFiles.ofKind("vault")) {
            if (!r.complete || dao.byCipherSha(r.sha256) != null) continue
            val meta = open(key, r.path) ?: continue
            dao.insert(
                VaultItem(
                    title = meta.optString("t", "কাগজ"), category = meta.optString("c", "other"),
                    expiresOn = if (meta.has("e")) meta.getLong("e") else null, mime = meta.optString("m", "application/octet-stream"),
                    size = meta.optLong("s", r.size), localPath = null, chatId = r.chatId, messageIds = r.messageIds,
                    cipherSha = r.sha256, createdAt = r.mtime * 1000,
                ),
            )
            n++
        }
        n
    }

    companion object {
        const val MAX_BYTES = 50L * 1024 * 1024
    }
}
