package shop.fileboxbd.autobackup.engine

import android.content.Context
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** All triggers of section 7. Android decides the exact minute; nothing here promises seconds. */
@Singleton
class Scheduler @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val kv: KeyValueStore,
    private val folders: shop.fileboxbd.autobackup.data.db.FolderDao,
) {
    private val wm get() = WorkManager.getInstance(ctx)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Turn the whole engine on. Safe to call again any time (boot, app start, after setup). */
    suspend fun enableAll() {
        kv.putLong(KEY_AUTO, 1)
        // One-time night jobs from the stage 3 build, now periodic.
        listOf("night-bulk", "wa-230", "wa-330", "wa-50").forEach { wm.cancelUniqueWork(it) }
        watchNewMedia()
        wm.enqueueUniquePeriodicWork(
            "scan-6h", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BackupWorker>(6, TimeUnit.HOURS).setConstraints(online).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "watchdog", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchdogWorker>(24, TimeUnit.HOURS).build(),
        )
        scheduleNightBulk()
        scheduleWhatsAppNight()
        wm.enqueueUniquePeriodicWork(
            "proof-weekly", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProofWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
                .setInitialDelay(1, TimeUnit.DAYS)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            "second-copy", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SecondCopyWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "vault-reminder", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<VaultReminderWorker>(24, TimeUnit.HOURS).build(),
        )
    }

    /** Starts a run at the next time any folder asked for. Set again after every run. */
    suspend fun timed() {
        val now = System.currentTimeMillis()
        val next = folders.all().filter { it.enabled }.mapNotNull { Schedules.nextStart(it.schedule, it.lastRun, now) }.minOrNull()
        if (next == null || !isOn()) {
            wm.cancelUniqueWork("timed")
            return
        }
        wm.enqueueUniqueWork(
            "timed", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(online).addTag(TAG_TIMED)
                .setInitialDelay(next - now, TimeUnit.MILLISECONDS).build(),
        )
    }

    /** Same as the night job but kept if one is already waiting. */
    suspend fun ensureNight() {
        if (!isOn()) return
        scheduleNightBulk(ExistingPeriodicWorkPolicy.KEEP)
        scheduleWhatsAppNight(ExistingPeriodicWorkPolicy.KEEP)
    }

    /** WhatsApp's chat copy and media right away (after setup, or "এখনই করুন"). */
    fun whatsAppNow() {
        wm.enqueueUniqueWork(
            "wa-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<WhatsAppNightWorker>()
                .setConstraints(online)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    fun secondCopyNow() {
        wm.enqueueUniqueWork(
            "second-copy-now", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SecondCopyWorker>().setInitialDelay(10, TimeUnit.SECONDS).build(),
        )
    }

    fun proofNow() {
        wm.enqueueUniqueWork(
            "proof-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ProofWorker>().setConstraints(online).build(),
        )
    }

    /** New phone restore: the first part on any network, the rest only on Wi-Fi. */
    suspend fun restoreAll(firstPhase: Boolean) {
        val net = if (firstPhase || kv.getLong(KEY_RESTORE_MOBILE) == 1L) NetworkType.CONNECTED else NetworkType.UNMETERED
        wm.enqueueUniqueWork(
            if (firstPhase) "restore-first" else "restore-all", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<RestoreAllWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
                .setInputData(Data.Builder().putBoolean(KEY_FIRST, firstPhase).build())
                .setInitialDelay(5, TimeUnit.SECONDS)
                .build(),
        )
    }

    suspend fun nightNeedsCharging(): Boolean = kv.getLong(KEY_NIGHT_CHARGING) != 0L

    suspend fun setNightNeedsCharging(on: Boolean) {
        kv.putLong(KEY_NIGHT_CHARGING, if (on) 1 else 0)
        if (isOn()) scheduleNightBulk()
    }

    suspend fun isOn(): Boolean = kv.getLong(KEY_AUTO) == 1L

    /** New photo or video: a few minutes' delay to catch several at once; set again after each run. */
    fun watchNewMedia() {
        val c = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofMinutes(2))
            .setTriggerContentMaxDelay(Duration.ofMinutes(10))
            .build()
        wm.enqueueUniqueWork(
            "media-trigger", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(c).addTag(TAG_MEDIA_TRIGGER).build(),
        )
    }

    /** The next slice of a long backup. */
    fun continueSoon(long: Boolean, delaySeconds: Long = 30) {
        wm.enqueueUniqueWork(
            "continue", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(online)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, long).build())
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build(),
        )
    }

    /** "এখনই করুন": starts at once while the app is open, as a foreground job. */
    fun runNow() {
        whatsAppNow()
        wm.enqueueUniqueWork(
            "now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(online)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, true).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    /**
     * Big videos and everything left: every night from 2 a.m., on Wi-Fi (and charging, unless
     * the person turned that off). Periodic, so it never has to be set again by hand.
     */
    suspend fun scheduleNightBulk(policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE) {
        val net = if (kv.getLong(DataBudget.KEY_MOBILE) != 0L) NetworkType.CONNECTED else NetworkType.UNMETERED
        val c = Constraints.Builder().setRequiredNetworkType(net).setRequiresCharging(nightNeedsCharging()).build()
        wm.enqueueUniquePeriodicWork(
            "night-bulk-daily", policy,
            PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(c)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, true).build())
                .setInitialDelay(delayUntil(LocalTime.of(2, 0)), TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    /** WhatsApp writes its copy around 2 a.m.; we look at 2:30, 3:30 and 5:00 every night. */
    fun scheduleWhatsAppNight(policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE) {
        for (t in listOf(LocalTime.of(2, 30), LocalTime.of(3, 30), LocalTime.of(5, 0))) {
            wm.enqueueUniquePeriodicWork(
                "wa-daily-${t.hour}${t.minute}", policy,
                PeriodicWorkRequestBuilder<WhatsAppNightWorker>(24, TimeUnit.HOURS)
                    .setConstraints(online)
                    .setInitialDelay(delayUntil(t), TimeUnit.MILLISECONDS)
                    .build(),
            )
        }
    }

    suspend fun setWhatsApp(chat: Boolean, media: Boolean) {
        kv.putLong(KEY_WA_ENABLED, if (chat) 1 else 0)
        kv.putLong(KEY_WA_MEDIA, if (media) 1 else 0)
    }

    companion object {
        const val KEY_LONG = "long"
        const val KEY_AUTO = "auto_backup_on"
        const val KEY_WA_ENABLED = "wa_auto_chat"
        const val KEY_WA_MEDIA = "wa_auto_media"
        const val TAG_TIMED = "timed"
        const val TAG_MEDIA_TRIGGER = "media-trigger"
        const val KEY_FIRST = "first_phase"
        const val KEY_RESTORE_MOBILE = "restore_on_mobile"
        const val KEY_NIGHT_CHARGING = "night_needs_charging"

        fun delayUntil(t: LocalTime, now: LocalDateTime = LocalDateTime.now()): Long {
            var next = now.toLocalDate().atTime(t)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next).toMillis()
        }
    }
}
