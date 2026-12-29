package shop.fileboxbd.autobackup.engine

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Battery saver help (section 7): ask for the exemption, and brand-specific steps. */
object BatteryGuide {
    fun ignoringOptimizations(ctx: Context): Boolean =
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)

    @SuppressLint("BatteryLife")
    fun requestExemption(ctx: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))

    fun appInfo(ctx: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    private val brand get() = Build.MANUFACTURER.lowercase()

    /** Steps in Bangla for the phone's brand. */
    fun steps(): Pair<String, List<String>> = when {
        brand in setOf("xiaomi", "redmi", "poco") -> "Xiaomi, Redmi, Poco" to listOf(
            "Settings > Apps > Manage apps > FileBox Auto Backup খুলুন।",
            "Autostart চালু করুন।",
            "Battery saver-এ গিয়ে No restrictions বাছুন।",
        )
        brand in setOf("oppo", "realme", "oneplus") -> "Realme, Oppo" to listOf(
            "Settings > Apps > App management > FileBox Auto Backup খুলুন।",
            "Battery usage-এ গিয়ে Allow background activity আর Allow auto launch চালু করুন।",
        )
        brand == "vivo" || brand == "iqoo" -> "Vivo" to listOf(
            "Settings > Battery > Background power consumption management খুলুন।",
            "FileBox Auto Backup-কে Allow করুন।",
            "Settings > Apps > Autostart-এ অ্যাপটা চালু করুন।",
        )
        brand == "samsung" -> "Samsung" to listOf(
            "Settings > Apps > FileBox Auto Backup > Battery খুলুন।",
            "Unrestricted বাছুন।",
            "Settings > Battery > Background usage limits-এ অ্যাপটা Never sleeping apps-এ রাখুন।",
        )
        brand in setOf("tecno", "infinix", "itel") -> "Tecno, Infinix, itel" to listOf(
            "Phone Master বা Settings > Apps > FileBox Auto Backup খুলুন।",
            "Auto-start চালু করুন, Battery-তে No restrictions বাছুন।",
            "Recent apps-এ অ্যাপটায় লক (তালা) দিয়ে রাখুন।",
        )
        else -> Build.MANUFACTURER to listOf(
            "Settings > Apps > FileBox Auto Backup > Battery খুলুন।",
            "Unrestricted বা No restrictions বাছুন।",
        )
    }

    /** The brand's own autostart page; null when unknown. The caller falls back to App info. */
    fun autostartIntent(): Intent? {
        val c = when {
            brand in setOf("xiaomi", "redmi", "poco") -> ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            brand in setOf("oppo", "realme") -> ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")
            brand == "vivo" || brand == "iqoo" -> ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
            brand in setOf("tecno", "infinix", "itel") -> ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")
            else -> null
        } ?: return null
        return Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
