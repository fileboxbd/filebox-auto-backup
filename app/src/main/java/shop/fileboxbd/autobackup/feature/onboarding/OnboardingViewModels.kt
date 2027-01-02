package shop.fileboxbd.autobackup.feature.onboarding

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.SourceFolder
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.scan.FolderScanner
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import java.io.File
import javax.inject.Inject

data class FolderSize(val files: Int, val bytes: Long)

const val KEY_ONBOARDED = "onboarded"

fun folderName(f: SourceFolder) = shop.fileboxbd.autobackup.core.media.kindLabel(f.kind, f.path)

/** Screen 08: which folders to keep. */
@HiltViewModel
class FoldersViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val ctx: android.content.Context,
    private val folders: FolderDao,
    private val scanner: FolderScanner,
    private val device: WaDevice,
    private val scheduler: Scheduler,
) : ViewModel() {
    val list: StateFlow<List<SourceFolder>> = folders.watch().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sizes = mutableStateMapOf<Long, FolderSize>()
    var message by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            scanner.ensureDefaults()
            measure()
        }
    }

    fun hasAccess() = device.hasFolderAccess()
    fun accessIntent() = device.allFilesIntent()

    fun measure() {
        viewModelScope.launch {
            for (f in folders.all()) {
                sizes[f.id] = withContext(Dispatchers.IO) { size(f) }
            }
        }
    }

    private fun size(f: SourceFolder): FolderSize {
        if (f.kind == "gallery") return gallerySize()
        if (f.kind == "alldocs") return FolderSize(0, 0) // counted on the files screen
        val dir = when (f.kind) {
            "wa_chat" -> WaApp.entries.firstNotNullOfOrNull { WaLayout.findRoot(it, device.storage) }?.let { File(it, WaLayout.DATABASES) }
            "wa_media" -> WaApp.entries.firstNotNullOfOrNull { WaLayout.findRoot(it, device.storage) }?.let { File(it, WaLayout.MEDIA) }
            else -> File(f.path)
        } ?: return FolderSize(0, 0)
        if (!dir.isDirectory) return FolderSize(0, 0)
        var n = 0
        var b = 0L
        val start = System.currentTimeMillis()
        for (x in dir.walkTopDown().onEnter { it == dir || !it.name.startsWith(".") }) {
            if (x.isFile && !x.name.startsWith(".")) {
                n++
                b += x.length()
            }
            if (System.currentTimeMillis() - start > 4000) break // rough is fine
        }
        return FolderSize(n, b)
    }

    /** Everything the gallery lists (other folders above take their own share first). */
    private fun gallerySize(): FolderSize = runCatching {
        var n = 0
        var b = 0L
        val sel = "${android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE} IN (1, 3)"
        ctx.contentResolver.query(
            android.provider.MediaStore.Files.getContentUri("external"),
            arrayOf(android.provider.MediaStore.MediaColumns.SIZE), sel, null, null,
        )?.use { c -> while (c.moveToNext()) { n++; b += c.getLong(0) } }
        FolderSize(n, b)
    }.getOrDefault(FolderSize(0, 0))

    fun toggle(f: SourceFolder, on: Boolean) {
        viewModelScope.launch {
            folders.update(f.copy(enabled = on))
            if (f.kind == "wa_chat" || f.kind == "wa_media") {
                val all = folders.all()
                scheduler.setWhatsApp(chat = all.any { it.kind == "wa_chat" && it.enabled }, media = all.any { it.kind == "wa_media" && it.enabled })
            }
        }
    }

    fun toggleAll(rows: List<SourceFolder>, on: Boolean) {
        viewModelScope.launch {
            rows.forEach { folders.update(it.copy(enabled = on)) }
            if (rows.any { it.kind == "wa_chat" || it.kind == "wa_media" }) scheduler.setWhatsApp(chat = on, media = on)
        }
    }

    fun setWifiOnlyAll(rows: List<SourceFolder>, wifiOnly: Boolean) {
        viewModelScope.launch { rows.forEach { folders.update(it.copy(rule = if (wifiOnly) "wifi" else "any")) } }
    }

    fun setWifiOnly(f: SourceFolder, wifiOnly: Boolean) {
        viewModelScope.launch { folders.update(f.copy(rule = if (wifiOnly) "wifi" else "any")) }
    }

    /** A folder picked with the system picker, turned into a normal path (all files access is given). */
    fun addTree(uri: Uri) {
        viewModelScope.launch {
            val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return@launch
            val vol = id.substringBefore(':')
            val rel = id.substringAfter(':', "")
            val base = if (vol == "primary") Environment.getExternalStorageDirectory() else File("/storage/$vol")
            val dir = if (rel.isEmpty()) base else File(base, rel)
            if (!dir.isDirectory) {
                message = "এই ফোল্ডারটা পড়া গেল না।"
                return@launch
            }
            val row = SourceFolder(kind = "custom", path = dir.path, enabled = true, rule = "wifi")
            val newId = folders.insert(row)
            if (newId > 0) sizes[newId] = withContext(Dispatchers.IO) { size(row) }
        }
    }
}

data class WaSetupApp(val app: WaApp, val installed: Boolean)

/** Screen 15: one-time WhatsApp setup with three conditions. */
@HiltViewModel
class WaSetupViewModel @Inject constructor(
    private val device: WaDevice,
    private val repo: WaRepo,
    private val scheduler: Scheduler,
    private val kv: KeyValueStore,
) : ViewModel() {
    var apps by mutableStateOf(emptyList<WaSetupApp>()); private set
    var chosen by mutableStateOf(WaApp.entries.first())
    var phone by mutableStateOf("")
    var access by mutableStateOf(false); private set
    var chatFile by mutableStateOf<shop.fileboxbd.autobackup.whatsapp.WaFile?>(null); private set
    var saved by mutableStateOf(false); private set

    fun refresh(batteryOk: Boolean) {
        viewModelScope.launch {
            apps = WaApp.entries.map { WaSetupApp(it, device.installed(it)) }
            if (apps.none { it.app == chosen && it.installed }) apps.firstOrNull { it.installed }?.let { chosen = it.app }
            access = device.hasFolderAccess()
            chatFile = if (access) withContext(Dispatchers.IO) { WaLayout.findRoot(chosen, device.storage)?.let { WaLayout.info(it).newest } } else null
            if (phone.isEmpty()) phone = repo.phone(chosen)?.removePrefix("+880")?.removePrefix("0") ?: ""
            this@WaSetupViewModel.batteryOk = batteryOk
        }
    }

    var batteryOk by mutableStateOf(false); private set

    val anyInstalled get() = apps.any { it.installed }
    private val phoneOk get() = phone.filter { it.isDigit() }.let { it.length == 10 && it.startsWith("1") }
    val ready get() = access && chatFile != null && batteryOk && phoneOk

    fun accessIntent() = device.allFilesIntent()

    fun turnOn(onDone: () -> Unit) {
        viewModelScope.launch {
            repo.savePhone(chosen, "+880" + phone.filter { it.isDigit() })
            scheduler.setWhatsApp(chat = true, media = true)
            scheduler.enableAll()
            scheduler.whatsAppNow() // first chat copy and media start now, not only at night
            kv.putLong(KEY_ONBOARDED, 1)
            saved = true
            onDone()
        }
    }

    /** No WhatsApp on this phone, or set up later: files still start. */
    fun skip(onDone: () -> Unit) {
        viewModelScope.launch {
            scheduler.enableAll()
            kv.putLong(KEY_ONBOARDED, 1)
            onDone()
        }
    }
}
