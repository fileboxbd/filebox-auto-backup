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
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.telegram.NoSpaceException
import shop.fileboxbd.autobackup.telegram.TdException
import shop.fileboxbd.autobackup.whatsapp.*
import java.io.File
import javax.inject.Inject

data class AppStatus(
    val app: WaApp,
    val installed: Boolean,
    val info: WaBackupInfo?,
    /** photos, videos, voice, documents */
    val media: Map<WaKind, Coverage>,
)

enum class WaKind { PHOTO, VIDEO, VOICE, DOC }

fun waKindOf(rel: String): WaKind = when (mediaTypeOf(rel)) {
    MediaType.PHOTO -> WaKind.PHOTO
    MediaType.VIDEO -> WaKind.VIDEO
    MediaType.AUDIO -> WaKind.VOICE
    else -> WaKind.DOC
}

@HiltViewModel
class WhatsAppViewModel @Inject constructor(
    private val repo: WaRepo,
    private val device: WaDevice,
    private val machine: RestoreMachine,
    private val scheduler: Scheduler,
) : ViewModel() {
    var apps by mutableStateOf<List<AppStatus>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var chosen by mutableStateOf(WaApp.WHATSAPP)
    var access by mutableStateOf(true); private set
    var snapshots by mutableStateOf<List<Manifest>>(emptyList()); private set
    var restoring by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    var percent by mutableStateOf<Float?>(null); private set
    var message by mutableStateOf<String?>(null)
    var good by mutableStateOf(false); private set

    val now: AppStatus? get() = apps.firstOrNull { it.app == chosen }
    fun copies(): List<Manifest> = snapshots.filter { it.pkg == chosen.pkg }

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            access = device.hasFolderAccess()
            apps = withContext(Dispatchers.IO) {
                WaApp.entries.map { app ->
                    val root = if (access) WaLayout.findRoot(app, device.storage) else null
                    AppStatus(app, device.installed(app), root?.let { WaLayout.info(it) }, if (access) media(app) else emptyMap())
                }
            }
            snapshots = withContext(Dispatchers.IO) { repo.snapshots() }
            if (!loaded) {
                // Show the app that is really used here.
                apps.firstOrNull { it.installed && it.info?.newest != null }?.let { chosen = it.app }
                    ?: apps.firstOrNull { it.installed }?.let { chosen = it.app }
                    ?: snapshots.firstOrNull()?.let { s -> WaApp.of(s.pkg)?.let { chosen = it } }
            }
            restoring = machine.current() != null
            loaded = true
        }
    }

    private fun media(app: WaApp): Map<WaKind, Coverage> {
        val out = HashMap<WaKind, Coverage>()
        for (root in WaLayout.mediaRoots(app, device.storage)) {
            val left = repo.pendingMedia(app, root).map { it.rel }.toSet()
            for (f in WaLayout.mediaFiles(root)) {
                val up = f.rel !in left
                out.merge(waKindOf(f.rel), Coverage(1, if (up) 1 else 0, if (up) f.size else 0, if (up) 0 else f.size)) { a, b -> a + b }
            }
        }
        return out
    }

    fun takeCopy() = act {
        val root = withContext(Dispatchers.IO) { WaLayout.findRoot(chosen, device.storage) } ?: throw NoBackupException()
        val m = repo.takeSnapshot(chosen, root, ::show)
        good = true
        message = "চ্যাটের নতুন কপি উঠেছে, ${BanglaFormat.size(m.totalSize)}।"
    }

    fun sendMedia() {
        scheduler.runNow()
        good = true
        message = "বাকি ছবি-ভিডিও উঠতে শুরু করছে। অ্যাপ বন্ধ করলেও চলবে।"
    }

    fun deleteCopy(m: Manifest) = act {
        repo.deleteSnapshot(m)
        good = true
        message = BanglaFormat.date(m.takenAt) + "-এর চ্যাটের কপি মুছে ফেলা হয়েছে।"
    }

    fun findInTelegram() = act {
        val n = repo.syncFromTelegram(::show)
        good = true
        message = if (n == 0) "Telegram-এ এখনো কোনো চ্যাটের কপি নেই।" else "${BanglaFormat.count(n.toLong())} চ্যাটের কপি পাওয়া গেছে।"
    }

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
}

fun explain(e: Exception): String = when (e) {
    is NoBackupException -> "WhatsApp এখনো চ্যাটের কপি বানায়নি। WhatsApp-এর Settings > Chats > Chat backup-এ গিয়ে একবার Back up চাপুন।"
    is WhatsAppBusyException -> "WhatsApp এখনো চ্যাটের কপি লিখছে। কয়েক মিনিট পরে আবার চেষ্টা করুন।"
    is NoSpaceException -> "ফোনে জায়গা কম। অন্তত ${BanglaFormat.size(e.neededBytes)} খালি লাগবে।"
    is TdException -> if (e.code == 429) "Telegram একটু থামতে বলেছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।" else "Telegram-এ পৌঁছানো গেল না। নেট দেখে আবার চেষ্টা করুন।"
    else -> "কাজটা শেষ হয়নি। নেট দেখে আবার চেষ্টা করুন।"
}
