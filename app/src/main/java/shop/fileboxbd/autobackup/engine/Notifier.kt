package shop.fileboxbd.autobackup.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import shop.fileboxbd.autobackup.MainActivity
import shop.fileboxbd.autobackup.R
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Notifier @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CH_WORK, "ব্যাকআপ চলছে", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "ব্যাকআপের সতর্কতা", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun working(text: String): Notification = Notification.Builder(ctx, CH_WORK)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("ব্যাকআপ চলছে")
        .setContentText(text)
        .setOngoing(true)
        .setContentIntent(open())
        .build()

    fun canPost(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun alert(id: Int, title: String, text: String) {
        if (!canPost()) return
        nm.notify(
            id,
            Notification.Builder(ctx, CH_ALERT)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open())
                .build(),
        )
    }

    companion object {
        const val CH_WORK = "work"
        const val CH_ALERT = "alert"
        const val ID_WORK = 10
        const val ID_WATCHDOG = 20
        const val ID_WA_STALE = 21
        const val ID_PROOF = 22
        const val ID_VAULT = 30
    }
}
