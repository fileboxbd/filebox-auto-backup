package shop.fileboxbd.autobackup.whatsapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Phone-side facts the WhatsApp screens need. No WhatsApp login, no reading of messages. */
@Singleton
class WaDevice @Inject constructor(@ApplicationContext private val ctx: Context) {
    val storage: File get() = Environment.getExternalStorageDirectory()

    fun installed(app: WaApp): Boolean = try {
        ctx.packageManager.getPackageInfo(app.pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun hasFolderAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Android 11+: the system "All files access" page for this app. */
    fun allFilesIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        } else null

    fun batteryPercent(): Int =
        (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    fun charging(): Boolean = (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).isCharging

    fun freeBytes(): Long = StatFs(storage.absolutePath).availableBytes

    fun onMeteredNetwork(): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun online(): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /** Opens WhatsApp itself. */
    fun openIntent(app: WaApp): Intent? = ctx.packageManager.getLaunchIntentForPackage(app.pkg)

    /** The system uninstall screen (section 8.7 step 3). */
    fun uninstallIntent(app: WaApp) = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")).putExtra(Intent.EXTRA_RETURN_RESULT, true)

    /** WhatsApp's own Play Store page (step 5). */
    fun storeIntent(app: WaApp): Intent {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.pkg}"))
        return if (market.resolveActivity(ctx.packageManager) != null) market
        else Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${app.pkg}"))
    }
}
