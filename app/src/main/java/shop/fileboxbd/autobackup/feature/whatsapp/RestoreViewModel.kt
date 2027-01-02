package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.whatsapp.*
import javax.inject.Inject

/**
 * Section 8.7, but the person only does what the app cannot: uninstall, install and tapping
 * "Restore" in WhatsApp. Everything between runs by itself. Each move is saved before the next.
 */
@HiltViewModel
class RestoreViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: WaRepo,
    private val device: WaDevice,
    private val machine: RestoreMachine,
) : ViewModel() {
    private val asked: String? = saved["key"]
    var loaded by mutableStateOf(false); private set
    var all by mutableStateOf<List<Manifest>>(emptyList()); private set
    var picked by mutableStateOf<Manifest?>(null)
    var state by mutableStateOf<RestoreState?>(null); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    var percent by mutableStateOf<Float?>(null); private set
    var problem by mutableStateOf<String?>(null)
    var passwordKnown by mutableStateOf(false)
    private var job: Job? = null
    /** The person pressed Cancel on Android's question. */
    private var saidNo = false

    val app: WaApp? get() = (state?.pkg ?: picked?.pkg)?.let { WaApp.of(it) }

    init {
        viewModelScope.launch {
            all = withContext(Dispatchers.IO) { repo.snapshots() }
            state = machine.current()
            val key = state?.snapshotKey ?: asked
            picked = all.firstOrNull { "${it.pkg}_${it.id}" == key } ?: all.firstOrNull()
            loaded = true
            if (state != null) run()
        }
    }

    fun uninstallIntent() = app?.let { device.uninstallIntent(it) }
    fun storeIntent() = app?.let { device.storeIntent(it) }
    fun openIntent() = app?.let { device.openIntent(it) }

    fun find() {
        job = viewModelScope.launch {
            busy = true
            runCatching { repo.syncFromTelegram(::show) }.onFailure { problem = "Telegram-এ পৌঁছানো গেল না। নেট দেখে আবার চেষ্টা করুন।" }
            all = withContext(Dispatchers.IO) { repo.snapshots() }
            picked = picked ?: all.firstOrNull()
            busy = false
            status = null
        }
    }

    fun begin() {
        val m = picked ?: return
        problem = when {
            !device.hasFolderAccess() -> "আগে ফাইল পড়ার অনুমতি দিন (সেটিংস থেকে)।"
            device.batteryPercent() in 0..29 && !device.charging() -> "চার্জ ৩০%-এর কম। চার্জে লাগিয়ে আবার চাপুন।"
            device.freeBytes() < (m.totalSize * 2.5).toLong() -> "ফোনে অন্তত ${BanglaFormat.size((m.totalSize * 2.5).toLong())} খালি জায়গা লাগবে।"
            m.cryptExt == "crypt15" && !passwordKnown -> "আগে নিশ্চিত করুন, WhatsApp ব্যাকআপের পাসওয়ার্ড বা কি আপনার জানা আছে।"
            else -> null
        }
        if (problem != null) return
        viewModelScope.launch {
            state = machine.begin(m.pkg, "${m.pkg}_${m.id}")
            run()
        }
    }

    /** Goes on as far as it can without the person. Also called each time the page comes back to the front. */
    fun run() {
        if (busy || state == null) return
        job = viewModelScope.launch {
            busy = true
            problem = null
            try {
                while (step()) Unit
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = explain(e)
            } finally {
                busy = false
                status = null
                percent = null
            }
        }
    }

    /** False when the next move is the person's. */
    private suspend fun step(): Boolean {
        val s = state ?: return false
        val a = app ?: return false
        val m = picked ?: run { problem = "এই চ্যাটের কপি আর নেই। অন্য দিনের কপি বাছুন।"; return false }
        when (s.step) {
            RestoreStep.PREPARE -> to(RestoreStep.SAFETY_COPY)
            RestoreStep.SAFETY_COPY -> {
                val root = withContext(Dispatchers.IO) { WaLayout.findRoot(a, device.storage) }
                if (device.installed(a) && root != null && withContext(Dispatchers.IO) { WaLayout.chatFiles(root) }.isNotEmpty()) {
                    status = "এখনকার চ্যাটের একটা কপি রাখা হচ্ছে"
                    repo.takeSnapshot(a, root, ::show)
                }
                to(RestoreStep.DOWNLOAD)
            }
            RestoreStep.DOWNLOAD -> {
                repo.downloadSnapshot(m, ::show)
                to(RestoreStep.UNINSTALL)
            }
            RestoreStep.UNINSTALL -> {
                if (device.installed(a)) {
                    if (!withContext(Dispatchers.IO) { repo.hasAside(a, device.storage) }) return false
                    // Android may still be removing it. Photos put back now would be deleted with it, so wait first.
                    status = "দেখা হচ্ছে আনইনস্টল হলো কি না"
                    val until = System.currentTimeMillis() + 25_000
                    while (!saidNo && device.installed(a) && System.currentTimeMillis() < until) kotlinx.coroutines.delay(700)
                    if (device.installed(a)) {
                        // Came back without uninstalling: WhatsApp gets its photos back.
                        withContext(Dispatchers.IO) { repo.putBack(a, device.storage) }
                        saidNo = false
                        return false
                    }
                }
                to(RestoreStep.PLACE)
            }
            RestoreStep.PLACE -> {
                status = "চ্যাটের ফাইল জায়গামতো বসানো হচ্ছে"
                withContext(Dispatchers.IO) {
                    val target = a.newRoot(device.storage)
                    repo.placeFiles(m, target)
                    repo.mediaBack(a, device.storage, target)
                }
                to(RestoreStep.INSTALL)
            }
            RestoreStep.INSTALL -> if (device.installed(a)) to(RestoreStep.RESTORE) else return false
            RestoreStep.RESTORE -> return false
            RestoreStep.MEDIA -> {
                repo.restoreMissingMedia(a, a.newRoot(device.storage), ::show)
                to(RestoreStep.CLEANUP)
            }
            RestoreStep.CLEANUP -> {
                withContext(Dispatchers.IO) { repo.cleanup(m); repo.dropAside(a, device.storage) }
                to(RestoreStep.DONE)
                machine.clear()
            }
            RestoreStep.DONE -> return false
        }
        return true
    }


    fun uninstallAnswer(canceled: Boolean) {
        saidNo = canceled
        run()
    }

    /** Just before Android's uninstall question: photos and voice are moved out of harm's way. */
    suspend fun protect(): Boolean {
        val a = app ?: return false
        saidNo = false
        status = "ছবি আর ভয়েস নিরাপদ জায়গায় সরানো হচ্ছে"
        val ok = withContext(Dispatchers.IO) { repo.setAside(a, device.storage) }
        status = null
        if (!ok) {
            // Could not be moved on this phone: then everything must be in Telegram first.
            val left = withContext(Dispatchers.IO) { WaLayout.mediaRoots(a, device.storage).sumOf { repo.pendingMedia(a, it).size } }
            if (left > 0) {
                problem = "${BanglaFormat.count(left.toLong())} ছবি-ভিডিও এখনো Telegram-এ ওঠেনি। আগে WhatsApp পাতায় গিয়ে সেগুলো তুলুন, নইলে হারিয়ে যাবে।"
                return false
            }
        }
        return true
    }

    fun chatsAreBack() {
        android.util.Log.i("FileBoxRestore", "person says the chats are back")
        viewModelScope.launch { to(RestoreStep.MEDIA); run() }
    }

    /** The rest of the photos can wait; they stay in Telegram. */
    fun skipMedia() {
        job?.cancel()
        viewModelScope.launch {
            job?.join()
            busy = false
            to(RestoreStep.CLEANUP)
            run()
        }
    }

    fun placeAgain() {
        viewModelScope.launch { to(RestoreStep.DOWNLOAD); run() }
    }

    fun cancelAll(done: () -> Unit) {
        job?.cancel()
        viewModelScope.launch {
            job?.join()
            app?.let { a -> withContext(Dispatchers.IO) { if (device.installed(a)) repo.putBack(a, device.storage) } }
            picked?.let { withContext(Dispatchers.IO) { repo.cleanup(it) } }
            machine.clear()
            state = null
            busy = false
            done()
        }
    }

    private suspend fun to(step: RestoreStep) {
        android.util.Log.i("FileBoxRestore", "${state?.step} -> $step")
        state = state?.let { machine.moveTo(it, step) }
    }

    private fun show(text: String, p: Float?) {
        status = text
        percent = p
    }
}
