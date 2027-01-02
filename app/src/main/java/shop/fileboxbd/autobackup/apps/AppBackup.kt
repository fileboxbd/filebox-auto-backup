package shop.fileboxbd.autobackup.apps

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.caption.Caption
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.telegram.FileSource
import shop.fileboxbd.autobackup.telegram.GroupRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.telegram.TransferProgress
import shop.fileboxbd.autobackup.telegram.Uploader
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class PhoneApp(val pkg: String, val label: String, val version: String, val size: Long, val files: List<File>)

/** Installers of the person's own apps. App data stays out: Android does not give it. */
@Singleton
class AppBackup @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val uploader: Uploader,
    private val groups: GroupRepo,
    private val index: IndexSync,
    private val remote: RemoteFileDao,
    private val kv: KeyValueStore,
) {
    suspend fun apps(): List<PhoneApp> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(main, 0).map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != ctx.packageName }
            .map { a ->
                val files = (listOf(a.sourceDir) + (a.splitSourceDirs?.toList() ?: emptyList())).map(::File).filter { it.isFile }
                PhoneApp(a.packageName, a.loadLabel(pm).toString(), runCatching { pm.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: "", files.sumOf { it.length() }, files)
            }.filter { it.files.isNotEmpty() }.sortedBy { it.label.lowercase() }
    }

    fun icon(pkg: String) = runCatching { ctx.packageManager.getApplicationIcon(pkg) }.getOrNull()

    fun pathOf(a: PhoneApp): String {
        val clean = (a.label + " " + a.version).replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return "$FOLDER/$clean." + if (a.files.size == 1) "apk" else "apks"
    }

    /** Names already in Telegram, to show a tick. */
    suspend fun saved(): Set<String> = remote.ofKind("file").filter { it.path.startsWith("$FOLDER/") && it.trashedAt == 0L }.map { it.path }.toSet()

    /** One APK goes as it is; an app in pieces goes as one .apks file (a zip of them). */
    suspend fun upload(a: PhoneApp, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val path = pathOf(a)
        val dir = File(ctx.cacheDir, "app-backup").apply { mkdirs() }
        val f = File(dir, path.substringAfterLast('/'))
        try {
            if (a.files.size == 1) a.files[0].copyTo(f, overwrite = true)
            else ZipOutputStream(f.outputStream().buffered()).use { z ->
                z.setLevel(0)
                a.files.forEach { x -> z.putNextEntry(ZipEntry(x.name)); x.inputStream().use { it.copyTo(z) }; z.closeEntry() }
            }
            val dev = kv.getString("device_id") ?: "phone"
            val chat = groups.ensureGroup().chatId
            val r = uploader.upload(FileSource(f), path, "file", dev, chat) { if (it is TransferProgress.Sending && it.total > 0) onProgress(it.done.toFloat() / it.total) }
            check(r.verified) { "size" }
            index.record(Caption("file", dev, path, r.size, System.currentTimeMillis() / 1000, r.sha256, 1, r.parts.size), chat, r.parts.sortedBy { it.partNo }.map { it.messageId })
        } finally {
            f.delete()
        }
    }

    /** Hands the file to Android's own installer, which asks the person. */
    suspend fun install(f: File) = withContext(Dispatchers.IO) {
        val pi = ctx.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        pi.openSession(id).use { s ->
            if (f.extension.equals("apks", true)) ZipFile(f).use { z ->
                z.entries().asSequence().filter { it.name.endsWith(".apk") }.forEach { e ->
                    s.openWrite(File(e.name).name, 0, e.size).use { o -> z.getInputStream(e).use { it.copyTo(o) }; s.fsync(o) }
                }
            } else s.openWrite("base.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val i = Intent(ctx, InstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            s.commit(PendingIntent.getBroadcast(ctx, id, i, flags).intentSender)
        }
    }

    companion object {
        const val FOLDER = "Apps"
    }
}

/** Opens Android's "install this app?" question. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        @Suppress("DEPRECATION")
        val ask = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
        ctx.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
