package shop.fileboxbd.autobackup.feature.tgtest

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.BackupGroup
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.NoSpaceException
import shop.fileboxbd.autobackup.telegram.TdException
import shop.fileboxbd.autobackup.telegram.TransferProgress
import shop.fileboxbd.autobackup.telegram.UploadSource
import shop.fileboxbd.autobackup.telegram.Uploader
import java.io.File
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject

data class LastUpload(val name: String, val size: Long, val sha256: String, val messageIds: List<Long>, val verified: Boolean)

/** Stage 1 check: log in, make the private group, send one file up and bring it back byte for byte. */
@HiltViewModel
class TgTestViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val auth: AuthRepo,
    private val groups: GroupRepo,
    private val uploader: Uploader,
    private val downloader: Downloader,
    private val kv: KeyValueStore,
) : ViewModel() {
    var group by mutableStateOf<BackupGroup?>(null); private set
    var groupError by mutableStateOf<String?>(null); private set
    var twoStepOn by mutableStateOf<Boolean?>(null); private set
    var progress by mutableStateOf<String?>(null); private set
    var percent by mutableStateOf<Float?>(null); private set
    var last by mutableStateOf<LastUpload?>(null); private set
    var result by mutableStateOf<String?>(null); private set
    var resultGood by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    private var job: Job? = null

    init {
        viewModelScope.launch {
            try {
                group = groups.ensureGroup()
            } catch (e: TdException) {
                groupError = "ব্যাকআপের গ্রুপ বানানো যায়নি: " + e.message
            }
            twoStepOn = runCatching { auth.hasTwoStepPassword() }.getOrNull()
            last = loadLast()
        }
    }

    fun upload(uri: Uri) {
        val g = group ?: return
        run {
            val src = UriSource(ctx, uri)
            val dev = deviceId()
            val r = uploader.upload(src, "test/" + src.name, "file", dev, g.chatId) { show(it) }
            val l = LastUpload(src.name, r.size, r.sha256, r.parts.map { it.messageId }, r.verified)
            saveLast(l)
            last = l
            resultGood = r.verified
            result = if (r.verified) {
                "উঠেছে। ${BanglaFormat.size(r.size)}, ${BanglaFormat.number(r.parts.size.toLong())}টি অংশে। Telegram-এর সাইজ আসলের সমান।"
            } else {
                "উঠেছে, কিন্তু Telegram-এর সাইজ আসলের সঙ্গে মেলেনি। আবার তুলে দেখুন।"
            }
        }
    }

    fun downloadAndCheck() {
        val g = group ?: return
        val l = last ?: return
        run {
            val out = File(ctx.cacheDir, "restore-test/" + l.name)
            try {
                val r = downloader.download(g.chatId, l.messageIds, out) { show(it) }
                resultGood = r.matches && r.sha256 == l.sha256
                result = if (resultGood) {
                    "নামানো ফাইল হুবহু মিলেছে। SHA-256: ${r.sha256.take(12)}…"
                } else {
                    "নামানো ফাইল মেলেনি। আসল ${l.sha256.take(12)}…, নামানো ${r.sha256.take(12)}…"
                }
            } finally {
                out.delete()
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun logOut() {
        viewModelScope.launch { runCatching { auth.logOut() } }
    }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        job = viewModelScope.launch {
            busy = true
            result = null
            try {
                block()
            } catch (e: NoSpaceException) {
                resultGood = false
                result = "ফোনে জায়গা কম। অন্তত ${BanglaFormat.size(e.neededBytes)} খালি লাগবে।"
            } catch (e: TdException) {
                resultGood = false
                result = if (e.code == 429) "Telegram একটু থামতে বলেছে, পরে আবার চেষ্টা করুন।" else "সমস্যা হয়েছে: " + e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                result = "থামানো হয়েছে।"
                throw e
            } catch (e: Exception) {
                resultGood = false
                result = "সমস্যা হয়েছে: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
                progress = null
                percent = null
            }
        }
    }

    private fun show(p: TransferProgress) {
        fun pct(done: Long, total: Long) = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
        when (p) {
            is TransferProgress.Hashing -> { percent = pct(p.done, p.total); progress = "ফাইলটা মাপা হচ্ছে" }
            is TransferProgress.Preparing -> { percent = null; progress = "অংশ ${n(p.part)}/${n(p.parts)} তৈরি হচ্ছে" }
            is TransferProgress.Sending -> { percent = pct(p.done, p.total); progress = "তোলা হচ্ছে, অংশ ${n(p.part)}/${n(p.parts)}" }
            is TransferProgress.Receiving -> { percent = pct(p.done, p.total); progress = "নামানো হচ্ছে, অংশ ${n(p.part)}/${n(p.parts)}" }
            is TransferProgress.Checking -> { percent = pct(p.done, p.total); progress = "SHA-256 মেলানো হচ্ছে" }
        }
    }

    private fun n(i: Int) = BanglaFormat.number(i.toLong())

    private suspend fun deviceId(): String = kv.getString(KEY_DEVICE) ?: UUID.randomUUID().toString().take(8).also { kv.putString(KEY_DEVICE, it) }

    private suspend fun saveLast(l: LastUpload) {
        kv.putString(KEY_LAST, listOf(l.name, l.size, l.sha256, l.messageIds.joinToString(","), l.verified).joinToString("|"))
    }

    private suspend fun loadLast(): LastUpload? {
        val s = kv.getString(KEY_LAST) ?: return null
        val p = s.split("|")
        if (p.size < 5) return null
        return LastUpload(p[0], p[1].toLong(), p[2], p[3].split(",").mapNotNull { it.toLongOrNull() }, p[4].toBoolean())
    }

    private companion object {
        const val KEY_DEVICE = "device_id"
        const val KEY_LAST = "tg_test_last"
    }
}

/** A document the user picked with the system file picker. */
class UriSource(private val ctx: Context, private val uri: Uri) : UploadSource {
    override val name: String
    override val size: Long
    override val mtime: Long = System.currentTimeMillis() / 1000
    override val localPath: String? = null

    init {
        var n = "file"
        var s = -1L
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                if (!c.isNull(0)) n = c.getString(0)
                if (!c.isNull(1)) s = c.getLong(1)
            }
        }
        name = n.replace('/', '_').replace('|', '_')
        size = if (s >= 0) s else ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    }

    override fun open(): InputStream = ctx.contentResolver.openInputStream(uri) ?: error("cannot open file")
}
