package shop.fileboxbd.autobackup.feature.freespace

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.LocalFile
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.telegram.Downloader
import shop.fileboxbd.autobackup.telegram.TransferDirs
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

data class Freeable(val f: LocalFile, val file: File, val twoCopies: Boolean)

/**
 * Screen 11 with the rules of section 9: a file is offered only when it has two copies,
 * or (no second copy) when it was just downloaded and matched and the person agreed.
 * Deleting goes through the system's own confirmation. WhatsApp's Databases never appear.
 */
@HiltViewModel
class FreeSpaceViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val files: FileDao,
    private val folders: FolderDao,
    private val remote: RemoteDao,
    private val downloader: Downloader,
    private val dirs: TransferDirs,
) : ViewModel() {
    val items = mutableStateListOf<Freeable>()
    val checkedNow = mutableStateMapOf<Long, Boolean>()
    val selected = mutableStateMapOf<Long, Boolean>()
    var loading by mutableStateOf(true); private set
    var checking by mutableStateOf(false); private set
    var agreed by mutableStateOf(false)
    /** All backed-up files by default; the person can narrow to the old ones (owner, 30 Dec). */
    var onlyOld by mutableStateOf(false)
    var note by mutableStateOf<String?>(null)
    private var pendingDelete: List<Freeable> = emptyList()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            loading = true
            val byId = folders.all().associateBy { it.id }
            val before = if (onlyOld) System.currentTimeMillis() - 30L * 24 * 3600 * 1000 else Long.MAX_VALUE
            val list = withContext(Dispatchers.IO) {
                files.freeable(before).mapNotNull { f ->
                    val folder = byId[f.folderId] ?: return@mapNotNull null
                    if (folder.kind == "wa_chat") return@mapNotNull null
                    val file = File(folder.path, f.relPath)
                    if (!file.isFile || file.length() != f.size) return@mapNotNull null
                    val copies = remote.ofFile(f.id)
                    if (copies.none { it.target == "tg_main" }) return@mapNotNull null
                    Freeable(f, file, copies.any { it.target == "sd" })
                }
            }
            items.clear()
            items.addAll(list)
            selected.clear()
            loading = false
        }
    }

    fun selectAll(on: Boolean) {
        items.forEach { selected[it.f.id] = on }
    }

    fun ready(x: Freeable) = x.twoCopies || checkedNow[x.f.id] == true

    /** Downloads each chosen one-copy file and compares SHA-256 now. */
    fun checkSelected() {
        viewModelScope.launch {
            checking = true
            val dir = File(dirs.cache, "free-check").apply { mkdirs() }
            for (x in items.filter { selected[it.f.id] == true && !ready(it) }) {
                val parts = remote.ofFile(x.f.id).filter { it.target == "tg_main" }.sortedBy { it.partNo }.distinctBy { it.partNo }
                if (parts.isEmpty() || parts.size != parts.first().partTotal) continue
                val out = File(dir, "c.bin")
                val ok = runCatching { downloader.download(parts.first().chatId, parts.map { it.messageId }, out).sha256 == x.f.sha256 }.getOrDefault(false)
                out.delete()
                checkedNow[x.f.id] = ok
                if (!ok) selected[x.f.id] = false
            }
            checking = false
        }
    }

    fun toDelete(): List<Freeable> = items.filter { selected[it.f.id] == true && ready(it) }

    val needsAgreement get() = toDelete().any { !it.twoCopies }

    /** Makes the small pictures, then returns the system delete request (Android 11+), or null for older phones. */
    suspend fun prepare(list: List<Freeable>): android.content.IntentSender? = withContext(Dispatchers.IO) {
        pendingDelete = list
        list.forEach { thumb(it) }
        if (Build.VERSION.SDK_INT < 30) return@withContext null
        val uris = list.mapNotNull { uriOf(it.file) }
        if (uris.isEmpty()) return@withContext null
        MediaStore.createDeleteRequest(ctx.contentResolver, uris).intentSender
    }

    /** After the system said yes (or for Android 10 and older, after our own confirmation). */
    fun deleted(legacy: Boolean) {
        viewModelScope.launch {
            var n = 0
            var bytes = 0L
            withContext(Dispatchers.IO) {
                for (x in pendingDelete) {
                    if (legacy) x.file.delete()
                    if (!x.file.exists()) {
                        files.update(x.f.copy(deletedLocally = true))
                        n++
                        bytes += x.f.size
                    }
                }
            }
            note = "${BanglaFormat.count(n.toLong())} ফাইল মুছে ${BanglaFormat.size(bytes)} খালি হলো। কপি Telegram-এ আছে, ফাইল পাতা থেকে নামাতে পারবেন।"
            pendingDelete = emptyList()
            load()
        }
    }

    private fun uriOf(f: File): Uri? {
        val cr = ctx.contentResolver
        val base = MediaStore.Files.getContentUri("external")
        cr.query(base, arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE), "${MediaStore.MediaColumns.DATA} = ?", arrayOf(f.absolutePath), null)?.use {
            if (it.moveToFirst()) {
                val id = it.getLong(0)
                return when (it.getInt(1)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    else -> ContentUris.withAppendedId(base, id)
                }
            }
        }
        return null
    }

    /** The original goes, a small picture stays in the app (section 9). */
    private fun thumb(x: Freeable) {
        if (Build.VERSION.SDK_INT < 29) return
        val out = File(ctx.filesDir, "thumbs/${x.f.id}.jpg")
        if (out.exists()) return
        out.parentFile?.mkdirs()
        val bmp: Bitmap? = runCatching {
            when (shop.fileboxbd.autobackup.core.media.mediaTypeOf(x.file.name)) {
                shop.fileboxbd.autobackup.core.media.MediaType.PHOTO -> ThumbnailUtils.createImageThumbnail(x.file, Size(256, 256), null)
                shop.fileboxbd.autobackup.core.media.MediaType.VIDEO -> ThumbnailUtils.createVideoThumbnail(x.file, Size(256, 256), null)
                else -> null
            }
        }.getOrNull()
        bmp?.let { b -> FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
    }
}

@Composable
fun FreeSpaceScreen(onBack: () -> Unit, onSettings: () -> Unit, vm: FreeSpaceViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var legacyAsk by remember { mutableStateOf(false) }
    val sys = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) vm.deleted(legacy = false)
    }
    val chosen = vm.toDelete()
    FbScreen("জায়গা খালি", onBack = onBack) {
        Text(
            "${BanglaFormat.size(chosen.sumOf { it.f.size })} খালি হবে",
            style = MaterialTheme.typography.headlineMedium, color = c.text,
        )
        Muted("যেসব ফাইলের কপি আপনার Telegram-এ উঠে আছে, সেগুলো এখানে। বেছে নিয়ে ফোন থেকে মুছলে জায়গা খালি হবে, কপি Telegram-এ থেকে যাবে। WhatsApp-এর চ্যাটের ফাইল কখনো এখানে আসে না।")
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            shop.fileboxbd.autobackup.core.ui.Choice("সব ফাইল", !vm.onlyOld) { vm.onlyOld = false; vm.load() }
            shop.fileboxbd.autobackup.core.ui.Choice("৩০ দিনের পুরোনো", vm.onlyOld) { vm.onlyOld = true; vm.load() }
        }
        vm.note?.let { Note(it, shop.fileboxbd.autobackup.core.ui.Tone.SAFE) }
        if (vm.loading) {
            Muted("তালিকা বানানো হচ্ছে…")
            return@FbScreen
        }
        if (vm.items.isEmpty()) {
            FbCard { Body("এখন মোছার মতো কিছু নেই।") }
            return@FbScreen
        }
        if (vm.items.any { !it.twoCopies }) {
            FbCard {
                Title("এক জায়গায় কপি আছে এমন ফাইল")
                Muted("এগুলোর কপি শুধু Telegram-এ। মোছার আগে এখনই নামিয়ে মিলিয়ে দেখা হবে। SD কার্ডে দ্বিতীয় কপি চালু করলে এই ধাপ লাগে না।")
                QuietButton("SD কার্ডে কপি চালু করুন") { onSettings() }
            }
        }
        val allOn = vm.items.isNotEmpty() && vm.items.all { vm.selected[it.f.id] == true }
        QuietButton(if (allOn) "সব বাদ দিন" else "সব বাছুন (${BanglaFormat.count(vm.items.size.toLong())})") { vm.selectAll(!allOn) }
        vm.items.take(300).forEach { x ->
            val sel = vm.selected[x.f.id] == true
            val ready = vm.ready(x)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card)
                    .clickable { vm.selected[x.f.id] = !sel }.heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = sel, onCheckedChange = { vm.selected[x.f.id] = it }, colors = CheckboxDefaults.colors(checkedColor = BrandRed))
                shop.fileboxbd.autobackup.core.ui.ThumbBox("t:${x.f.id}", x.file.name, Modifier.padding(end = 10.dp).size(48.dp)) {
                    shop.fileboxbd.autobackup.core.media.Thumbs.local(x.file)
                }
                Column(Modifier.weight(1f)) {
                    Body(x.file.name)
                    Text(
                        BanglaFormat.size(x.f.size) + " · " + when {
                            x.twoCopies -> "দুই জায়গায় কপি"
                            vm.checkedNow[x.f.id] == true -> "এইমাত্র মিলেছে"
                            vm.checkedNow[x.f.id] == false -> "মেলেনি, মোছা যাবে না"
                            else -> "মোছার আগে মিলিয়ে দেখা হবে"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ready) Safe else Warning,
                    )
                }
            }
        }
        val unchecked = vm.items.count { vm.selected[it.f.id] == true && !vm.ready(it) }
        if (unchecked > 0) {
            PrimaryButton(if (vm.checking) "মিলিয়ে দেখা হচ্ছে…" else "${BanglaFormat.count(unchecked.toLong())} ফাইল এখনই মিলিয়ে দেখুন", enabled = !vm.checking) { vm.checkSelected() }
        }
        if (vm.needsAgreement) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.agreed = !vm.agreed }) {
                Checkbox(checked = vm.agreed, onCheckedChange = { vm.agreed = it }, colors = CheckboxDefaults.colors(checkedColor = BrandRed))
                Muted("বুঝেছি, কিছু ফাইলের কপি শুধু আমার Telegram-এ থাকবে।", Modifier.weight(1f))
            }
        }
        PrimaryButton("জায়গা খালি করুন", enabled = chosen.isNotEmpty() && !vm.checking && (!vm.needsAgreement || vm.agreed)) {
            scope.launch {
                val sender = vm.prepare(chosen)
                if (sender != null) {
                    LockState.expectReturn()
                    sys.launch(IntentSenderRequest.Builder(sender).build())
                } else if (Build.VERSION.SDK_INT < 30) {
                    legacyAsk = true
                } else {
                    vm.note = "এই ফাইলগুলো ফোনের গ্যালারির তালিকায় নেই, তাই এখান থেকে মোছা গেল না।"
                }
            }
        }
    }
    if (legacyAsk) {
        AlertDialog(
            onDismissRequest = { legacyAsk = false },
            title = { Text("${BanglaFormat.count(chosen.size.toLong())} ফাইল মুছবেন?") },
            text = { Text("ফোন থেকে মুছে যাবে। কপি Telegram-এ থাকবে।") },
            confirmButton = { TextButton(onClick = { legacyAsk = false; vm.deleted(legacy = true) }) { Text("মুছুন", color = BrandRed) } },
            dismissButton = { TextButton(onClick = { legacyAsk = false }) { Text("না", color = c.text) } },
        )
    }
}
