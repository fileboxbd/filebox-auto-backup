package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.whatsapp.Manifest
import shop.fileboxbd.autobackup.whatsapp.RestoreMachine
import shop.fileboxbd.autobackup.whatsapp.RestoreState
import shop.fileboxbd.autobackup.whatsapp.RestoreStep
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import javax.inject.Inject

/** Section 8.7, one step at a time. Each move is saved before the next one starts. */
@HiltViewModel
class RestoreViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: WaRepo,
    private val device: WaDevice,
    private val machine: RestoreMachine,
) : ViewModel() {
    private val requestedKey: String? = saved["key"]

    var state by mutableStateOf<RestoreState?>(null); private set
    var snapshot by mutableStateOf<Manifest?>(null); private set
    var phone by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    var percent by mutableStateOf<Float?>(null); private set
    var problem by mutableStateOf<String?>(null); private set
    var passwordConfirmed by mutableStateOf(false)
    var showTroubleshoot by mutableStateOf(false)

    val app: WaApp? get() = state?.pkg?.let { WaApp.of(it) }

    init {
        viewModelScope.launch {
            val current = machine.current()
            val key = current?.snapshotKey ?: requestedKey
            val m = repo.snapshots().firstOrNull { "${it.pkg}_${it.id}" == key }
            snapshot = m
            state = when {
                current != null -> current
                m != null -> machine.begin(m.pkg, key!!)
                else -> null
            }
            state?.let { phone = repo.phone(WaApp.of(it.pkg) ?: WaApp.WHATSAPP) }
        }
    }

    fun installedNow(): Boolean = app?.let { device.installed(it) } ?: false
    fun uninstallIntent() = app?.let { device.uninstallIntent(it) }
    fun storeIntent() = app?.let { device.storeIntent(it) }

    /** Step 0: battery 30%+, free space 2.5x the snapshot, crypt15 password question. */
    fun checkPrepare() = act {
        val m = snapshot ?: return@act
        val need = (m.totalSize * 2.5).toLong()
        when {
            device.batteryPercent() < 30 && !device.charging() -> problem = "চার্জ ৩০%-এর বেশি রাখুন, অথবা চার্জে লাগান।"
            device.freeBytes() < need -> problem = "ফোনে অন্তত ${BanglaFormat.size(need)} খালি জায়গা লাগবে।"
            m.cryptExt == "crypt15" && !passwordConfirmed -> problem = "এনক্রিপ্টেড ব্যাকআপের পাসওয়ার্ড বা কি হাতে আছে, সেটা নিশ্চিত করুন।"
            !device.hasFolderAccess() -> problem = "WhatsApp পাতায় গিয়ে ফোল্ডার পড়ার অনুমতি দিন।"
            else -> next(RestoreStep.SAFETY_COPY)
        }
    }

    /** Step 1: a fresh copy of today's chats and all media, before anything is touched. */
    fun safetyCopy() = act {
        val a = app ?: return@act
        val root = WaLayout.findRoot(a, device.storage)
        if (device.installed(a) && root != null && WaLayout.chatFiles(root).isNotEmpty()) {
            val m = repo.takeSnapshot(a, root, ::show)
            check(repo.verify(m, ::show)) { "safety copy did not verify" }
            repo.uploadMedia(a, root, onStatus = ::show)
            val left = repo.pendingMedia(a, root).size
            if (left > 0) {
                problem = "${BanglaFormat.count(left.toLong())} মিডিয়া ফাইল এখনো ওঠেনি। সেগুলো না উঠলে আনইনস্টল করা নিরাপদ নয়।"
                return@act
            }
        }
        next(RestoreStep.DOWNLOAD)
    }

    fun download() = act {
        val m = snapshot ?: return@act
        repo.downloadSnapshot(m, ::show)
        next(if (device.installed(app!!)) RestoreStep.UNINSTALL else RestoreStep.PLACE)
    }

    fun afterUninstall() = act {
        if (device.installed(app!!)) problem = "${app!!.label} এখনো ফোনে আছে। আনইনস্টল শেষ করে আবার চাপুন।"
        else next(RestoreStep.PLACE)
    }

    fun place() = act {
        val m = snapshot ?: return@act
        repo.placeFiles(m, app!!.newRoot(device.storage))
        next(RestoreStep.INSTALL)
    }

    fun afterInstall() = act {
        if (!device.installed(app!!)) problem = "${app!!.label} এখনো ইনস্টল হয়নি।"
        else next(RestoreStep.RESTORE)
    }

    fun chatsAreBack() = act { next(RestoreStep.MEDIA) }

    fun media() = act {
        val n = repo.restoreMissingMedia(app!!, app!!.newRoot(device.storage), ::show)
        status = null
        problem = null
        next(RestoreStep.CLEANUP)
        if (n > 0) problem = null
    }

    fun cleanup() = act {
        snapshot?.let { repo.cleanup(it) }
        next(RestoreStep.DONE)
        machine.clear()
    }

    fun cancelAll() = act {
        snapshot?.let { repo.cleanup(it) }
        machine.clear()
        state = null
    }

    private suspend fun next(step: RestoreStep) {
        state = state?.let { machine.moveTo(it, step) }
    }

    private fun show(text: String, p: Float?) {
        status = text
        percent = p
    }

    private fun act(block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            problem = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "সমস্যা হয়েছে: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
                status = null
                percent = null
            }
        }
    }
}
