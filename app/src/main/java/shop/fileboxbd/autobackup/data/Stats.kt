package shop.fileboxbd.autobackup.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.storage.StorageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.scan.FolderScanner
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import javax.inject.Inject
import javax.inject.Singleton

/** How many of a kind the phone has and how many of them are in Telegram. */
data class Coverage(val total: Int = 0, val up: Int = 0, val bytesUp: Long = 0, val bytesLeft: Long = 0) {
    val left: Int get() = (total - up).coerceAtLeast(0)
    operator fun plus(o: Coverage) = Coverage(total + o.total, up + o.up, bytesUp + o.bytesUp, bytesLeft + o.bytesLeft)
}

data class PhoneSpace(val total: Long = 0, val free: Long = 0) {
    val used: Long get() = total - free
}

@Singleton
class Stats @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val files: FileDao,
    private val scanner: FolderScanner,
    private val wa: WaRepo,
    private val device: WaDevice,
    private val budget: DataBudget,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val busy = Mutex()
    private val whatsapp = MutableStateFlow(Coverage())
    /** False until the phone was looked at once; before that numbers would mislead. */
    val ready = MutableStateFlow(false)
    val space = MutableStateFlow(PhoneSpace())

    val bySource = combine(
        files.watchOnPhone().conflate().onEach { delay(900) }.map { all ->
            all.filter { it.state != FileState.SKIPPED }.groupBy { sourceOfPath(it.path) }.mapValues { (_, l) ->
                val (up, left) = l.partition { it.state == FileState.VERIFIED }
                Coverage(l.size, up.size, up.sumOf { it.size }, left.sumOf { it.size })
            }
        }.flowOn(Dispatchers.Default),
        whatsapp,
    ) { phone, w -> phone + (Source.WHATSAPP to (phone[Source.WHATSAPP] ?: Coverage()) + w) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** [scan] also walks the folders for new files. */
    suspend fun refresh(scan: Boolean) = withContext(Dispatchers.IO) {
        if (!busy.tryLock()) return@withContext
        try {
            readSpace()
            if (!device.hasFolderAccess()) return@withContext
            if (scan) runCatching { scanner.ensureDefaults(); scanner.scan() }
            var c = Coverage()
            for (app in WaApp.entries) for (root in WaLayout.mediaRoots(app, device.storage)) {
                val all = WaLayout.mediaFiles(root)
                val left = wa.pendingMedia(app, root)
                val leftBytes = left.sumOf { it.size }
                c += Coverage(all.size, all.size - left.size, all.sumOf { it.size } - leftBytes, leftBytes)
            }
            whatsapp.value = c
            ready.value = true
        } finally {
            busy.unlock()
        }
    }

    private fun readSpace() {
        val sm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val total = runCatching { sm.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrElse { device.storage.totalSpace }
        space.value = PhoneSpace(total, runCatching { device.freeBytes() }.getOrDefault(0))
    }

    /** What the waiting files wait for, in plain words; null when nothing stands in the way. */
    suspend fun why(): String? = when {
        !device.hasFolderAccess() -> "ফাইল পড়ার অনুমতি নেই। অনুমতি দিলেই উঠতে শুরু করবে।"
        Progress.paused.value -> "ব্যাকআপ থামানো আছে।"
        device.batteryPercent() in 0..19 && !device.charging() -> "চার্জ ২০%-এর নিচে। চার্জে দিলে আবার উঠবে।"
        !device.online() -> "নেট নেই। নেট পেলেই উঠবে।"
        device.onMeteredNetwork() && !budget.mobileOn() -> "Wi-Fi পেলে উঠবে। মোবাইল ডেটায় ব্যাকআপ বন্ধ রাখা আছে।"
        device.onMeteredNetwork() && !budget.allows(5L * 1024 * 1024) -> "আজকের মোবাইল ডেটার সীমা শেষ। Wi-Fi দিলে সব উঠবে।"
        else -> null
    }
}
