package shop.fileboxbd.autobackup.feature.papers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.crypto.PinStore
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.data.index.VaultItem
import shop.fileboxbd.autobackup.vault.TooBigException
import shop.fileboxbd.autobackup.vault.VaultRepo
import java.io.File
import javax.inject.Inject

enum class PapersStage { LOADING, START, NEW_PIN, SHOW_KEY, CONFIRM_KEY, RECOVER, LOCKED, OPEN }

@HiltViewModel
class PapersViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val repo: VaultRepo,
    private val pins: PinStore,
) : ViewModel() {
    var stage by mutableStateOf(PapersStage.LOADING); private set
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false); private set
    var recoveryCode by mutableStateOf(""); private set
    var biometric by mutableStateOf(false); private set
    var viewing by mutableStateOf<VaultItem?>(null); private set
    var pages by mutableStateOf<List<Bitmap>>(emptyList()); private set
    var adding by mutableStateOf(false)
    private var newKey: ByteArray? = null
    private var firstPin: String? = null
    val items = repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch { decide() }
        viewModelScope.launch { LockState.papersOpen.collect { open -> if (!open && stage == PapersStage.OPEN) { close(); stage = PapersStage.LOCKED } } }
    }

    private suspend fun decide() {
        biometric = pins.biometricOn()
        stage = when {
            !repo.isSetUp() -> PapersStage.START
            !pins.isSet() -> PapersStage.NEW_PIN
            LockState.papersOpen.value -> PapersStage.OPEN
            else -> PapersStage.LOCKED
        }
    }

    fun startNew() {
        val (k, code) = repo.newKey()
        newKey = k
        recoveryCode = code
        stage = PapersStage.NEW_PIN
    }

    fun startRecover() {
        stage = PapersStage.RECOVER
    }

    /** First entry, then the same again. */
    fun pinEntered(pin: String) {
        val first = firstPin
        if (first == null) {
            firstPin = pin
            error = null
            return
        }
        if (first != pin) {
            firstPin = null
            error = "দুবার একই PIN দিন।"
            return
        }
        viewModelScope.launch {
            pins.set(pin)
            firstPin = null
            stage = if (newKey != null) PapersStage.SHOW_KEY else { LockState.openPapers(); PapersStage.OPEN }
        }
    }

    val confirmingPin get() = firstPin != null

    /** The person types two groups back, so we know it was written down (section 9). */
    fun confirmKey(g3: String, g9: String) {
        val groups = recoveryCode.split('-')
        if (g3.trim().uppercase() == groups[2] && g9.trim().uppercase() == groups[8]) {
            repo.confirm(newKey!!)
            newKey = null
            error = null
            LockState.openPapers()
            stage = PapersStage.OPEN
        } else {
            error = "মেলেনি। লিখে রাখা রিকভারি কি দেখে আবার দিন।"
        }
    }

    fun toConfirm() {
        stage = PapersStage.CONFIRM_KEY
    }

    fun recover(code: String) {
        viewModelScope.launch {
            busy = true
            val ok = runCatching { repo.restore(code) }.getOrDefault(false)
            busy = false
            if (!ok) {
                error = "রিকভারি কি মেলেনি। প্রতিটি অক্ষর মিলিয়ে দেখুন।"
                return@launch
            }
            error = null
            stage = if (pins.isSet()) { LockState.openPapers(); PapersStage.OPEN } else PapersStage.NEW_PIN
        }
    }

    fun unlock(pin: String) {
        viewModelScope.launch {
            val wait = pins.waitSeconds()
            if (wait > 0) {
                error = "${BanglaFormat.number(wait)} সেকেন্ড পরে আবার চেষ্টা করুন।"
                return@launch
            }
            if (pins.check(pin)) {
                error = null
                LockState.openPapers()
                LockState.unlockApp()
                stage = PapersStage.OPEN
                runCatching { repo.importFromIndex() }
            } else {
                error = "PIN মেলেনি।"
            }
        }
    }

    fun unlockedByBiometric() {
        LockState.openPapers()
        LockState.unlockApp()
        stage = PapersStage.OPEN
    }

    fun changeBiometric(on: Boolean) {
        viewModelScope.launch {
            pins.setBiometric(on)
            biometric = on
        }
    }

    fun add(uri: Uri, title: String, category: String, expiresOn: Long?) {
        viewModelScope.launch {
            busy = true
            error = try {
                repo.add(uri, title.ifBlank { "কাগজ" }, category, expiresOn)
                adding = false
                null
            } catch (e: TooBigException) {
                "৫০ MB-এর বড় ফাইল রাখা যায় না।"
            } catch (e: Exception) {
                "রাখা গেল না। নেট দেখে আবার চেষ্টা করুন।"
            }
            busy = false
        }
    }

    fun open(item: VaultItem) {
        viewModelScope.launch {
            busy = true
            try {
                val bytes = repo.open(item)
                pages = withContext(Dispatchers.Default) { render(bytes, item.mime) }
                viewing = item
                error = if (pages.isEmpty()) "এই ধরনের ফাইল অ্যাপের ভেতরে দেখানো যায় না।" else null
            } catch (e: Exception) {
                error = "খোলা গেল না। নেট দেখে আবার চেষ্টা করুন।"
            }
            busy = false
        }
    }

    fun close() {
        viewing = null
        pages = emptyList()
    }

    fun setExpiry(item: VaultItem, epochDay: Long?) {
        viewModelScope.launch { repo.update(item.copy(expiresOn = epochDay)) }
    }

    fun delete(item: VaultItem) {
        viewModelScope.launch {
            busy = true
            error = runCatching { repo.delete(item) }.fold({ null }, { "মোছা গেল না। নেট দেখে আবার চেষ্টা করুন।" })
            close()
            busy = false
        }
    }

    /** Pictures are shown straight from memory. A PDF is written for a moment to the app's cache and removed at once. */
    private fun render(bytes: ByteArray, mime: String): List<Bitmap> {
        if (mime.startsWith("image/")) return listOfNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        if (mime != "application/pdf") return emptyList()
        val dir = File(ctx.cacheDir, "papers-view").apply { mkdirs() }
        val tmp = File(dir, "v.pdf")
        try {
            tmp.writeBytes(bytes)
            val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = PdfRenderer(pfd)
            try {
                return (0 until minOf(r.pageCount, 10)).map { i ->
                    val p = r.openPage(i)
                    try {
                        val w = 1080
                        val h = (w.toFloat() * p.height / p.width).toInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        p.close()
                    }
                }
            } finally {
                r.close()
                pfd.close()
            }
        } finally {
            tmp.delete()
        }
    }

    override fun onCleared() {
        close()
    }
}
