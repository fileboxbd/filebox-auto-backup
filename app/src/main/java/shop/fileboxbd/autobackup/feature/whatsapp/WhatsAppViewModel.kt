package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.telegram.NoSpaceException
import shop.fileboxbd.autobackup.telegram.TdException
import shop.fileboxbd.autobackup.whatsapp.Manifest
import shop.fileboxbd.autobackup.whatsapp.NoBackupException
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaBackupInfo
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import shop.fileboxbd.autobackup.whatsapp.WhatsAppBusyException
import java.io.File
import javax.inject.Inject

data class AppStatus(
    val app: WaApp,
    val installed: Boolean,
    val info: WaBackupInfo?,
    val pendingMedia: Int,
    val phone: String?,
)

@HiltViewModel
class WhatsAppViewModel @Inject constructor(
    private val repo: WaRepo,
    private val device: WaDevice,
    private val machine: shop.fileboxbd.autobackup.whatsapp.RestoreMachine,
    private val kv: shop.fileboxbd.autobackup.core.kv.KeyValueStore,
) : ViewModel() {
    var autoOn by mutableStateOf(false); private set
    /** "pkg_id" of a restore that was started and not finished. */
    var ongoingRestore by mutableStateOf<String?>(null); private set
    var apps by mutableStateOf<List<AppStatus>>(emptyList()); private set
    var access by mutableStateOf(false); private set
    var snapshots by mutableStateOf<List<Manifest>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    var percent by mutableStateOf<Float?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    var good by mutableStateOf(false); private set

    val allFilesIntent get() = device.allFilesIntent()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            autoOn = kv.getLong(shop.fileboxbd.autobackup.engine.Scheduler.KEY_AUTO) == 1L &&
                kv.getLong(shop.fileboxbd.autobackup.engine.Scheduler.KEY_WA_ENABLED) != 0L
            access = device.hasFolderAccess()
            apps = withContext(Dispatchers.IO) {
                WaApp.entries.map { app ->
                    val root = if (access) WaLayout.findRoot(app, device.storage) else null
                    AppStatus(
                        app = app,
                        installed = device.installed(app),
                        info = root?.let { WaLayout.info(it) },
                        pendingMedia = if (access) WaLayout.mediaRoots(app, device.storage).sumOf { repo.pendingMedia(app, it).size } else 0,
                        phone = repo.phone(app),
                    )
                }
            }
            snapshots = repo.snapshots()
            ongoingRestore = machine.current()?.snapshotKey
        }
    }

    fun savePhone(app: WaApp, phone: String) {
        viewModelScope.launch {
            repo.savePhone(app, phone.trim())
            refresh()
        }
    }

    fun takeSnapshot(app: WaApp) = act {
        val root = rootOf(app)
        val m = repo.takeSnapshot(app, root, ::show)
        good = true
        message = "চ্যাটের কপি উঠেছে: ${BanglaFormat.count(m.files.size.toLong())} ফাইল, ${BanglaFormat.size(m.totalSize)}। এখন যাচাই করে নিন।"
    }

    fun verify(m: Manifest) = act {
        val ok = repo.verify(m, ::show)
        good = ok
        message = if (ok) "যাচাই হয়েছে। নামিয়ে দেখা হয়েছে, প্রতিটা ফাইল হুবহু মিলেছে।"
        else "যাচাইয়ে কিছু ফাইল মেলেনি। আবার চ্যাটের কপি নিন।"
    }

    fun deleteSnapshot(m: Manifest) = act {
        repo.deleteSnapshot(m)
        good = true
        message = BanglaFormat.dateTime(m.takenAt) + "-এর চ্যাটের কপি মুছে ফেলা হয়েছে।"
    }

    fun uploadMedia(app: WaApp) = act {
        val roots = WaLayout.mediaRoots(app, device.storage)
        val n = roots.sumOf { repo.uploadMedia(app, it, onStatus = ::show) }
        val left = withContext(Dispatchers.IO) { roots.sumOf { repo.pendingMedia(app, it).size } }
        good = left == 0
        message = when {
            n == 0 -> "সব মিডিয়া আগেই উঠে আছে।"
            left == 0 -> "${BanglaFormat.count(n.toLong())} মিডিয়া ফাইল উঠেছে।"
            else -> "${BanglaFormat.count((n - left).toLong())} উঠেছে, ${BanglaFormat.count(left.toLong())} বাকি। বাকিগুলো নিজে নিজে আবার চেষ্টা হবে।"
        }
    }

    fun syncFromTelegram() = act {
        val n = repo.syncFromTelegram(::show)
        good = true
        message = "Telegram থেকে ${BanglaFormat.count(n.toLong())} চ্যাটের কপির খোঁজ পাওয়া গেছে।"
    }

    private fun rootOf(app: WaApp): File =
        WaLayout.findRoot(app, device.storage) ?: throw NoBackupException()

    private fun show(text: String, p: Float?) {
        status = text
        percent = p
    }

    private fun act(block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            message = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                good = false
                message = explain(e)
            } finally {
                busy = false
                status = null
                percent = null
                refresh()
            }
        }
    }

    private fun explain(e: Exception): String = when (e) {
        is NoBackupException -> "WhatsApp এখনো চ্যাটের কপি বানায়নি। WhatsApp-এর Settings > Chats > Chat backup-এ গিয়ে একবার Back up চাপুন।"
        is WhatsAppBusyException -> "WhatsApp এখনো চ্যাটের কপি লিখছে। কয়েক মিনিট পরে আবার চেষ্টা করুন।"
        is NoSpaceException -> "ফোনে জায়গা কম। অন্তত ${BanglaFormat.size(e.neededBytes)} খালি লাগবে।"
        is TdException -> if (e.code == 429) "Telegram একটু থামতে বলেছে, নিজেই আবার চেষ্টা করুন একটু পরে।" else "Telegram-এ সমস্যা: " + e.message
        else -> "সমস্যা হয়েছে: " + (e.message ?: e.javaClass.simpleName)
    }
}
