package shop.fileboxbd.autobackup.feature.files

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.mediaTypeOf
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.Choice
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.ThumbBox
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.restore.FileFetch
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.telegram.RemoteThumbs
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaLayout
import java.io.File
import javax.inject.Inject

enum class When(val label: String, val days: Long?) { ANY("যেকোনো সময়", null), WEEK("এই সপ্তাহ", 7), MONTH("৩০ দিন", 30), YEAR("এক বছর", 365) }

sealed interface Fetch {
    data class Running(val p: Float) : Fetch
    data class Done(val file: File) : Fetch
    data object Failed : Fetch
}

/** Screen 04: by folder, with the pictures themselves instead of long file names. */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class FilesViewModel @Inject constructor(
    private val dao: RemoteFileDao,
    private val sync: IndexSync,
    private val fetcher: FileFetch,
    private val thumbs: RemoteThumbs,
    private val device: WaDevice,
) : ViewModel() {
    private val q = MutableStateFlow("")
    var query by mutableStateOf("")
        private set
    var source by mutableStateOf<Source?>(null)
    var period by mutableStateOf(When.ANY)
    var syncing by mutableStateOf(false); private set
    var syncNote by mutableStateOf<String?>(null); private set
    val fetches = mutableStateMapOf<Long, Fetch>()
    val results = q.debounce(250).flatMapLatest { dao.search(it, 3000) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (sync.lastSync() == null && dao.count() == 0) refreshIndex()
        }
    }

    fun onQuery(s: String) {
        query = s
        q.value = s.trim()
    }

    fun filter(list: List<RemoteFile>): List<RemoteFile> {
        val now = System.currentTimeMillis() / 1000
        val days = period.days
        return list.filter { r ->
            (source == null || sourceOfPath(r.path) == source) && (days == null || r.mtime > now - days * 86400)
        }
    }

    /** The copy still on this phone, if it is there and unchanged. */
    fun localOf(r: RemoteFile): File? = anyLocal(r)?.takeIf { it.length() == r.size }

    /** For the picture only, a file at the same place is good enough even if it changed a little. */
    private fun anyLocal(r: RemoteFile): File? {
        val f = if (r.kind == "wa_media") {
            val app = WaApp.of(r.path.substringBefore('/')) ?: return null
            val root = WaLayout.findRoot(app, device.storage) ?: return null
            File(root, r.path.substringAfter('/'))
        } else {
            File(device.storage, r.path)
        }
        return f.takeIf { it.isFile }
    }

    /** On the grid the photo itself is fetched only on Wi-Fi; in the preview always. */
    suspend fun thumb(r: RemoteFile, big: Boolean = false): Bitmap? =
        anyLocal(r)?.let { Thumbs.local(it) }
            ?: r.ids().firstOrNull()?.let { thumbs.get(r.chatId, it, r.path, allowFull = big || !device.onMeteredNetwork()) }

    fun refreshIndex() {
        if (syncing) return
        viewModelScope.launch {
            syncing = true
            syncNote = "Telegram থেকে তালিকা আনা হচ্ছে…"
            syncNote = try {
                val r = sync.sync { syncNote = "${BanglaFormat.count(it.toLong())} বার্তা দেখা হয়েছে…" }
                "তালিকা হালনাগাদ: ${BanglaFormat.count(r.files.toLong())} নতুন ফাইল"
            } catch (e: Exception) {
                "তালিকা আনা গেল না। নেট দেখে আবার চেষ্টা করুন।"
            }
            syncing = false
        }
    }

    fun fetch(r: RemoteFile) {
        if (fetches[r.id] is Fetch.Running) return
        viewModelScope.launch {
            fetches[r.id] = Fetch.Running(0f)
            fetches[r.id] = try {
                Fetch.Done(fetcher.fetch(r) { fetches[r.id] = Fetch.Running(it) })
            } catch (e: Exception) {
                Fetch.Failed
            }
        }
    }
}

private fun isPicture(r: RemoteFile) = mediaTypeOf(r.path).let { it == MediaType.PHOTO || it == MediaType.VIDEO }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(startSource: String? = null, vm: FilesViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    remember(startSource) { if (startSource != null) vm.source = Source.entries.firstOrNull { it.name == startSource }; 0 }
    val all by vm.results.collectAsState()
    val list = vm.filter(all)
    val present = remember(all) { all.map { sourceOfPath(it.path) }.toSet() }
    var shown by remember(vm.source, vm.period, vm.query) { mutableIntStateOf(60) }
    var open by remember { mutableStateOf<RemoteFile?>(null) }
    FbScreen("ফাইল") {
        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::onQuery,
            leadingIcon = { Icon(FbIcons.Search, contentDescription = null) },
            placeholder = { Text("নাম দিয়ে খুঁজুন") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("সব ফোল্ডার", vm.source == null) { vm.source = null }
            Source.entries.filter { it in present }.forEach { s -> Choice(s.label, vm.source == s) { vm.source = s } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            When.entries.forEach { w -> Choice(w.label, vm.period == w) { vm.period = w } }
        }
        vm.syncNote?.let { Note(it, Tone.SAFE) }
        if (list.isEmpty()) {
            FbCard {
                Body(if (vm.query.isBlank()) "এখানে এখনো কোনো ফাইল নেই।" else "এই নামে কিছু পাওয়া যায়নি।")
                Muted("ব্যাকআপ হওয়া ফাইল এখানে আসে। অন্য ফোনের ব্যাকআপ দেখতে তালিকা হালনাগাদ করুন।")
            }
        }
        val pics = list.filter(::isPicture)
        val others = list.filterNot(::isPicture)
        if (pics.isNotEmpty()) {
            Muted("${BanglaFormat.count(pics.size.toLong())} ছবি ও ভিডিও। দেখতে চাপুন।")
            pics.take(shown).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { r ->
                        ThumbBox(
                            key = "f:${r.id}", name = r.path,
                            modifier = Modifier.weight(1f).aspectRatio(1f).clickable { open = r },
                            contentDescription = sourceOfPath(r.path).label + ", " + BanglaFormat.date(r.mtime * 1000),
                        ) { vm.thumb(r) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (pics.size > shown) QuietButton("আরও দেখান") { shown += 60 }
        }
        if (others.isNotEmpty()) {
            if (pics.isNotEmpty()) Muted("অন্যান্য ফাইল")
            others.take(150).forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).clickable { open = r }
                        .heightIn(min = 64.dp).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ThumbBox("f:${r.id}", r.path, Modifier.size(48.dp)) { null }
                    Column(Modifier.weight(1f)) {
                        Body(r.name)
                        Muted(sourceOfPath(r.path).label + " · " + BanglaFormat.size(r.size) + (if (r.mtime > 0) " · " + BanglaFormat.date(r.mtime * 1000) else ""))
                    }
                }
            }
        }
        QuietButton(if (vm.syncing) "হালনাগাদ হচ্ছে…" else "Telegram থেকে তালিকা হালনাগাদ", enabled = !vm.syncing) { vm.refreshIndex() }
        Muted("নামানো ফাইল যায় Download/FileBox Restore ফোল্ডারে।")
    }
    open?.let { r -> Preview(vm, r, onOpen = { openFile(ctx, it) }) { open = null } }
}

@Composable
private fun Preview(vm: FilesViewModel, r: RemoteFile, onOpen: (File) -> Unit, onDismiss: () -> Unit) {
    val c = LocalFileBoxColors.current
    val f = vm.fetches[r.id]
    val local = remember(r.id) { vm.localOf(r) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sourceOfPath(r.path).label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isPicture(r)) {
                    ThumbBox("p:${r.id}", r.path, Modifier.fillMaxWidth().aspectRatio(1f)) { vm.thumb(r, big = true) }
                }
                Text(r.name, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                Text(
                    BanglaFormat.size(r.size) + (if (r.mtime > 0) " · " + BanglaFormat.dateTime(r.mtime * 1000) else ""),
                    style = MaterialTheme.typography.bodyMedium, color = c.text,
                )
                if (local != null) Text("এটা এখনো ফোনে আছে, কপি Telegram-এ।", color = Safe, style = MaterialTheme.typography.bodySmall)
                when (f) {
                    is Fetch.Running -> LinearProgressIndicator(progress = { f.p }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                    is Fetch.Done -> Text("নামানো হয়েছে, মিলিয়ে দেখা।", color = Safe, style = MaterialTheme.typography.bodySmall)
                    Fetch.Failed -> Text("নামানো গেল না। আবার চেষ্টা করুন।", color = BrandRed, style = MaterialTheme.typography.bodySmall)
                    null -> Unit
                }
            }
        },
        confirmButton = {
            when (f) {
                is Fetch.Done -> TextButton(onClick = { onOpen(f.file) }) { Text("খুলুন", color = BrandRed) }
                is Fetch.Running -> TextButton(onClick = {}, enabled = false) { Text("নামছে…") }
                else -> TextButton(onClick = { vm.fetch(r) }) { Text("নামান", color = BrandRed) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বন্ধ") } },
    )
}

private fun openFile(ctx: android.content.Context, file: File) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    LockState.expectReturn()
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
