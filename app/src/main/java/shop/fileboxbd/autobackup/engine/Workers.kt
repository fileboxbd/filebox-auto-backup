package shop.fileboxbd.autobackup.engine

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.telegram.TdClient
import shop.fileboxbd.autobackup.telegram.TdReady
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import shop.fileboxbd.autobackup.whatsapp.WaRepo

private fun foreground(n: Notifier, text: String) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(Notifier.ID_WORK, n.working(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
        ForegroundInfo(Notifier.ID_WORK, n.working(text))
    }

/** Null when Telegram is ready; otherwise what the job should return: try again, or stop after 5 tries. */
private suspend fun CoroutineWorker.notConnected(td: TdClient): androidx.work.ListenableWorker.Result? = when (td.awaitReady()) {
    TdReady.READY -> null
    TdReady.LOGGED_OUT -> androidx.work.ListenableWorker.Result.success()
    TdReady.NOT_YET -> if (runAttemptCount < 5) androidx.work.ListenableWorker.Result.retry() else androidx.work.ListenableWorker.Result.success()
}

/**
 * Files and photos. Each run is a slice of about 8 minutes; if work is left,
 * the next slice is queued as a new worker (section 7).
 */
@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val runner: BackupRunner,
    private val scheduler: Scheduler,
    private val notifier: Notifier,
    private val kv: KeyValueStore,
    private val device: WaDevice,
    private val wa: WaRepo,
    private val budget: DataBudget,
    private val meta: shop.fileboxbd.autobackup.data.index.MetaSync,
) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(notifier, "ফাইল Telegram-এ উঠছে")

    override suspend fun doWork(): Result {
        val long = inputData.getBoolean(Scheduler.KEY_LONG, false)
        // "সব থামান" holds until the person starts again, also after the phone was off.
        if (kv.getLong(KEY_PAUSED) == 1L) {
            Progress.setPaused(true)
            if (tags.contains(Scheduler.TAG_MEDIA_TRIGGER)) scheduler.watchNewMedia()
            return Result.success()
        }
        // Battery under 20 % and not charging: stop and wait (screen 03).
        if (device.batteryPercent() in 0..19 && !device.charging()) {
            kv.putString(KEY_LAST_OUTCOME, "LOW_BATTERY")
            return Result.success()
        }
        // Android may refuse a long job from the background; then it must stay inside the short limit.
        val longOk = long && runCatching { setForeground(getForegroundInfo()) }.isSuccess
        val slice = if (longOk) 50L * 60 * 1000 else 8L * 60 * 1000
        val end = System.currentTimeMillis() + slice
        val outcome = runner.run(end)
        if (outcome == RunOutcome.BUSY) {
            if (tags.contains(Scheduler.TAG_MEDIA_TRIGGER)) scheduler.watchNewMedia()
            if (tags.contains(Scheduler.TAG_TIMED)) scheduler.timed()
            return Result.success()
        }
        kv.putString(KEY_LAST_OUTCOME, outcome.name)
        if (outcome == RunOutcome.LOGGED_OUT) tellLoggedOut()
        // Telegram did not open in time: try again soon, a few times, then leave it to the next regular run.
        val tries = if (outcome == RunOutcome.CONNECTING) (kv.getLong(KEY_CONNECT_TRIES) ?: 0L) + 1 else 0L
        kv.putLong(KEY_CONNECT_TRIES, tries)
        // WhatsApp's photos, videos and voice go up with the phone's own files, not only at night.
        var waLeft = false
        var waLater = false
        if (!Progress.paused.value && outcome != RunOutcome.LOGGED_OUT && outcome != RunOutcome.CONNECTING && outcome != RunOutcome.NO_PERMISSION && kv.getLong(Scheduler.KEY_WA_MEDIA) != 0L) {
            val metered = device.onMeteredNetwork()
            if (!metered || budget.mobileOn()) {
                for (app in WaApp.entries) {
                    for (root in WaLayout.mediaRoots(app, device.storage)) {
                        try {
                            wa.uploadMedia(app, root, allow = { if (metered) budget.allows(it) else true }, used = { budget.record(it, metered) }, deadline = end) { _, _ -> }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            waLater = true
                        }
                        if (System.currentTimeMillis() > end && wa.pendingMedia(app, root).isNotEmpty()) waLeft = true
                    }
                }
            }
        }
        if (tags.contains(Scheduler.TAG_MEDIA_TRIGGER)) scheduler.watchNewMedia() // trigger must be set again after each run
        runCatching { scheduler.timed() }
        runCatching { meta.pushIfNeeded() }
        if (outcome == RunOutcome.MORE || waLeft || tries in 1L..5L) scheduler.continueSoon(long)
        else if (waLater || outcome == RunOutcome.FLOOD_WAIT || outcome == RunOutcome.RETRY_LATER) scheduler.continueSoon(long, 20 * 60)
        return Result.success()
    }

    /** A real logout needs the person, so say it at once, at most once a day. */
    private suspend fun tellLoggedOut() {
        val today = DataBudget.today()
        if (kv.getString(KEY_LOGOUT_ALERT) == today) return
        kv.putString(KEY_LOGOUT_ALERT, today)
        notifier.alert(Notifier.ID_WATCHDOG, "Telegram-এ আবার লগইন লাগবে", "ব্যাকআপ থেমে আছে। অ্যাপ খুলে একবার লগইন করুন।")
    }

    companion object {
        const val KEY_PAUSED = "paused"
        const val KEY_LAST_OUTCOME = "last_outcome"
        private const val KEY_CONNECT_TRIES = "connect_tries"
        private const val KEY_LOGOUT_ALERT = "logout_last_alert"
    }
}

/** WhatsApp chat copy at night: 2:30, again 3:30 and 5:00 if WhatsApp had not written yet (section 7). */
@HiltWorker
class WhatsAppNightWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val repo: WaRepo,
    private val device: WaDevice,
    private val budget: DataBudget,
    private val kv: KeyValueStore,
    private val notifier: Notifier,
    private val scheduler: Scheduler,
    private val td: TdClient,
) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(notifier, "WhatsApp চ্যাটের কপি উঠছে")

    override suspend fun doWork(): Result {
        if (!device.hasFolderAccess() || kv.getLong(Scheduler.KEY_WA_ENABLED) == 0L || kv.getLong(BackupWorker.KEY_PAUSED) == 1L) return Result.success()
        runCatching { setForeground(getForegroundInfo()) }
        notConnected(td)?.let { return it }
        val metered = device.onMeteredNetwork()
        for (app in WaApp.entries) {
            val root = WaLayout.findRoot(app, device.storage) ?: continue
            val info = WaLayout.info(root)
            val newest = info.newest ?: continue
            if (System.currentTimeMillis() - newest.mtime > 48L * 3600 * 1000) {
                notifier.alert(Notifier.ID_WA_STALE, "WhatsApp চ্যাটের কপি পুরোনো", "WhatsApp দুই দিন ধরে চ্যাটের কপি বানায়নি। WhatsApp-এর Chat backup একবার দেখে নিন।")
            }
            val fp = WaLayout.fingerprint(root)
            if (kv.getString("wa_last_fp_${app.pkg}") == fp) continue // nothing new tonight
            val size = WaLayout.chatFiles(root).sumOf { it.size }
            if (metered && !budget.allows(size)) continue
            try {
                val m = repo.takeSnapshot(app, root) { _, _ -> }
                budget.record(m.totalSize, metered)
                kv.putString("wa_last_fp_${app.pkg}", fp)
                if (!metered) repo.verify(m) { _, _ -> } // download check only on Wi-Fi
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
            if ((!metered || budget.mobileOn()) && kv.getLong(Scheduler.KEY_WA_MEDIA) != 0L) {
                runCatching {
                    repo.uploadMedia(app, root, allow = { if (metered) budget.allows(it) else true }, used = { budget.record(it, metered) }) { _, _ -> }
                }
            }
        }
        return Result.success()
    }
}

/** Once a day: if nothing went up for 24 hours, say why (section 7). At most one a day. */
@HiltWorker
class WatchdogWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val runner: BackupRunner,
    private val notifier: Notifier,
    private val kv: KeyValueStore,
    private val device: WaDevice,
    private val scheduler: Scheduler,
    private val td: TdClient,
    private val bin: shop.fileboxbd.autobackup.restore.Bin,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        scheduler.ensureNight() // safety net if a night job was lost
        if (td.awaitReady() == TdReady.READY) runCatching { bin.purgeOld() }
        if (kv.getLong(KEY_NO_ALERTS) == 1L || kv.getLong(BackupWorker.KEY_PAUSED) == 1L) return Result.success()
        val last = runner.lastRun() ?: return Result.success()
        if (System.currentTimeMillis() - last < 48L * 3600 * 1000) return Result.success()
        val today = DataBudget.today()
        if (kv.getString(KEY_LAST_ALERT) == today) return Result.success()
        val reason = when {
            !device.hasFolderAccess() -> "ফোল্ডার পড়ার অনুমতি সরে গেছে।"
            kv.getString(BackupWorker.KEY_LAST_OUTCOME) == RunOutcome.LOGGED_OUT.name -> "Telegram থেকে লগআউট হয়ে গেছে।"
            kv.getString(BackupWorker.KEY_LAST_OUTCOME) == RunOutcome.WAIT_WIFI.name -> "Wi-Fi পাওয়া যায়নি।"
            kv.getString(BackupWorker.KEY_LAST_OUTCOME) == RunOutcome.BUDGET_USED.name -> "আজকের মোবাইল ডেটার সীমা শেষ।"
            else -> "ব্যাটারি সেভার হয়তো আটকেছে। অ্যাপের ব্যাটারি গাইড দেখুন।"
        }
        notifier.alert(Notifier.ID_WATCHDOG, "২ দিন ব্যাকআপ হয়নি", reason)
        kv.putString(KEY_LAST_ALERT, today)
        return Result.success()
    }

    companion object {
        const val KEY_NO_ALERTS = "stuck_alerts_off"
        private const val KEY_LAST_ALERT = "watchdog_last_alert"
    }
}

/** Weekly restore test on Wi-Fi (section 9). Tells the person only when something did not match. */
@HiltWorker
class ProofWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val proof: shop.fileboxbd.autobackup.restore.ProofRunner,
    private val notifier: Notifier,
    private val td: TdClient,
) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(notifier, "ব্যাকআপ মিলিয়ে দেখা হচ্ছে")

    override suspend fun doWork(): Result {
        notConnected(td)?.let { return it }
        val s = proof.run(20)
        if (s.bad > 0) {
            notifier.alert(Notifier.ID_PROOF, "${shop.fileboxbd.autobackup.core.format.BanglaFormat.number(s.bad.toLong())}টি ফাইল মেলেনি", "সেগুলো আবার উঠছে। অ্যাপের প্রমাণ পাতায় দেখুন।")
        }
        return Result.success()
    }
}

/** Copies safe files to the SD card folder the person picked. */
@HiltWorker
class SecondCopyWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val second: shop.fileboxbd.autobackup.restore.SecondCopy,
    private val scheduler: Scheduler,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val n = second.run(System.currentTimeMillis() + 8L * 60 * 1000)
        if (n >= 300) scheduler.secondCopyNow() // more left
        return Result.success()
    }
}

/** New phone: brings files back, first the recent photos and papers, then the rest on Wi-Fi. */
@HiltWorker
class RestoreAllWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val restore: shop.fileboxbd.autobackup.restore.RestoreAll,
    private val notifier: Notifier,
    private val scheduler: Scheduler,
    private val td: TdClient,
) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(notifier, "পুরোনো ফাইল ফোনে আসছে")

    override suspend fun doWork(): Result {
        val first = inputData.getBoolean(Scheduler.KEY_FIRST, true)
        runCatching { setForeground(getForegroundInfo()) }
        notConnected(td)?.let { return it }
        val n = restore.run(first, System.currentTimeMillis() + 50L * 60 * 1000)
        val left = restore.pending(first).isNotEmpty()
        when {
            left && n > 0 -> scheduler.restoreAll(first)
            left && runAttemptCount < 5 -> return Result.retry() // nothing came down: no room or a bad connection
            first -> scheduler.restoreAll(false)
        }
        return Result.success()
    }
}

/** Reminds 60, 30 and 7 days before a paper's expiry (section 9). */
@HiltWorker
class VaultReminderWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val vault: shop.fileboxbd.autobackup.data.index.VaultDao,
    private val notifier: Notifier,
    private val kv: KeyValueStore,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val today = java.time.LocalDate.now().toEpochDay()
        for (item in vault.all()) {
            val left = (item.expiresOn ?: continue) - today
            val step = listOf(7L, 30L, 60L).firstOrNull { left in 0..it } ?: continue
            val key = "vault_reminded_${item.id}_$step"
            if (kv.getLong(key) != null) continue
            notifier.alert(
                Notifier.ID_VAULT + item.id.toInt() % 1000,
                "একটা কাগজের মেয়াদ শেষ হচ্ছে",
                "${shop.fileboxbd.autobackup.core.format.BanglaFormat.number(left)} দিন বাকি। অ্যাপের কাগজ পাতায় দেখুন।",
            )
            kv.putLong(key, System.currentTimeMillis())
        }
        return Result.success()
    }
}
