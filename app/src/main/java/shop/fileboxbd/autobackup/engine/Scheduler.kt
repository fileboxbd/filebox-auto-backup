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
) {
    private val wm get() = WorkManager.getInstance(ctx)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Turn the whole engine on. Safe to call again any time (boot, app start, after setup). */
    suspend fun enableAll() {
        kv.putLong(KEY_AUTO, 1)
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
    fun continueSoon(long: Boolean) {
        wm.enqueueUniqueWork(
            "continue", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(online)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, long).build())
                .setInitialDelay(30, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build(),
        )
    }

    /** "এখনই করুন": starts at once while the app is open, as a foreground job. */
    fun runNow() {
        wm.enqueueUniqueWork(
            "now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(online)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, true).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    /** Big videos and everything left: from 2 a.m., on Wi-Fi and charging. */
    fun scheduleNightBulk() {
        val c = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build()
        wm.enqueueUniqueWork(
            "night-bulk", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(c)
                .setInputData(Data.Builder().putBoolean(KEY_LONG, true).build())
                .setInitialDelay(delayUntil(LocalTime.of(2, 0)), TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    /** WhatsApp writes its copy around 2 a.m.; we look at 2:30, 3:30 and 5:00. */
    fun scheduleWhatsAppNight() {
        for (t in listOf(LocalTime.of(2, 30), LocalTime.of(3, 30), LocalTime.of(5, 0))) {
            wm.enqueueUniqueWork(
                "wa-${t.hour}${t.minute}", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WhatsAppNightWorker>()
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
        const val TAG_MEDIA_TRIGGER = "media-trigger"

        fun delayUntil(t: LocalTime, now: LocalDateTime = LocalDateTime.now()): Long {
            var next = now.toLocalDate().atTime(t)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next).toMillis()
        }
    }
}
