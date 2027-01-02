package shop.fileboxbd.autobackup.feature.files

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.window.Dialog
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
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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

sealed interface Fetch {
    data class Running(val p: Float) : Fetch
    data class Done(val file: File) : Fetch
    data object Failed : Fetch
}

data class Coverage(val total: Int, val up: Int) {
    val left: Int get() = (total - up).coerceAtLeast(0)
}

/** A document being opened inside the app. */
sealed interface DocState {
    data class Loading(val p: Float) : DocState
    data class Ready(val file: File) : DocState
    data object Big : DocState
    data object Failed : DocState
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
    private val deleter: shop.fileboxbd.autobackup.restore.BackupDeleter,
    private val local: shop.fileboxbd.autobackup.data.db.FileDao,
    private val scanner: shop.fileboxbd.autobackup.scan.FolderScanner,
    private val wa: shop.fileboxbd.autobackup.whatsapp.WaRepo,
    private val scheduler: shop.fileboxbd.autobackup.engine.Scheduler,
    private val budget: shop.fileboxbd.autobackup.engine.DataBudget,
) : ViewModel() {
    val selected = androidx.compose.runtime.mutableStateListOf<Long>()
    var note by mutableStateOf<String?>(null)
    var deleting by mutableStateOf(false); private set
    private var pending: List<RemoteFile> = emptyList()
    private val q = MutableStateFlow("")
    var query by mutableStateOf("")
        private set
    var source by mutableStateOf<Source?>(null)
    var syncing by mutableStateOf(false); private set
    var syncNote by mutableStateOf<String?>(null); private set
    val fetches = mutableStateMapOf<Long, Fetch>()
    /** On the phone and already up, for gallery and documents. */
    val onPhone = local.watchOnPhone()
        .map { all ->
            all.filter { it.state != "SKIPPED" }.groupBy { sourceOfPath(it.path) }
                .mapValues { (_, l) -> Coverage(l.size, l.count { it.state == "VERIFIED" }) }
        }
        .conflate().flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    var waCoverage by mutableStateOf<Coverage?>(null); private set
    var why by mutableStateOf<String?>(null); private set
    var counting by mutableStateOf(true); private set

    /** Looks at the phone again, so the count is of what is there now. */
    suspend fun count(first: Boolean) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (first && device.hasFolderAccess()) runCatching { scanner.ensureDefaults(); scanner.scan() }
            var total = 0
            var left = 0
            for (app in WaApp.entries) for (root in WaLayout.mediaRoots(app, device.storage)) {
                total += WaLayout.mediaFiles(root).size
                left += wa.pendingMedia(app, root).size
            }
            waCoverage = Coverage(total, total - left)
        }
        why = when {
            !device.hasFolderAccess() -> "ফোল্ডার পড়ার অনুমতি নেই। সেটিংস থেকে অনুমতি দিন।"
            shop.fileboxbd.autobackup.engine.Progress.paused.value -> "ব্যাকআপ থামানো আছে।"
            device.onMeteredNetwork() && !budget.mobileOn() -> "Wi-Fi পেলে উঠবে। মোবাইল ডেটায় ব্যাকআপ বন্ধ রাখা আছে।"
            device.onMeteredNetwork() && !budget.allows(5L * 1024 * 1024) -> "আজকের মোবাইল ডেটার সীমা শেষ। Wi-Fi দিলে সব একবারে উঠবে।"
            device.onMeteredNetwork() -> "মোবাইল ডেটায় প্রতিদিন অল্প করে ওঠে, বড় ভিডিও বাদ থাকে। Wi-Fi দিলে সব উঠবে।"
            else -> null
        }
        counting = false
    }

    fun sendAll() {
        viewModelScope.launch {
            shop.fileboxbd.autobackup.engine.Progress.setPaused(false)
            local.retryProblems()
            scheduler.runNow()
            note = "বাকিগুলো উঠতে শুরু করছে। অ্যাপ বন্ধ করলেও চলবে।"
        }
    }

    val docs = mutableStateMapOf<Long, DocState>()
    val results = q.debounce(250).flatMapLatest { dao.search(it, 20000) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (sync.lastSync() == null && dao.count() == 0) refreshIndex()
        }
    }

    fun onQuery(s: String) {
        query = s
        q.value = s.trim()
    }

    fun filter(list: List<RemoteFile>): List<RemoteFile> =
        list.filter { source == null || sourceOfPath(it.path) == source }

    /** From the phone if the same file is still here, otherwise from Telegram into the cache. */
    fun viewDoc(r: RemoteFile, evenIfBig: Boolean = false) {
        if (docs[r.id] is DocState.Loading) return
        viewModelScope.launch {
            docs[r.id] = DocState.Loading(0f)
            val local = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { localOf(r) }
            docs[r.id] = when {
                local != null -> DocState.Ready(local)
                !evenIfBig && r.size > 20L * 1024 * 1024 -> DocState.Big
                else -> try {
                    DocState.Ready(fetcher.view(r) { docs[r.id] = DocState.Loading(it) })
                } catch (e: Exception) {
                    DocState.Failed
                }
            }
        }
    }

    /** The copy still on this phone, if it is there and unchanged. */
    fun localOf(r: RemoteFile): File? = anyLocal(r)?.takeIf { it.length() == r.size }

    /** For the picture only, a file at the same place is good enough even if it changed a little. */
    fun anyLocal(r: RemoteFile): File? {
        val f = if (r.kind == "wa_media") {
            val app = WaApp.of(r.path.substringBefore('/')) ?: return null
            val rel = r.path.substringAfter('/')
            WaLayout.mediaRoots(app, device.storage).map { File(it, rel) }.firstOrNull { it.isFile } ?: return null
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

    fun toggle(r: RemoteFile) {
        if (r.id in selected) selected.remove(r.id) else selected.add(r.id)
    }

    /** Remember what to delete while the system's own question is up. */
    fun setPending(items: List<RemoteFile>) {
        pending = items
    }

    fun phoneFiles(items: List<RemoteFile>): List<File> = items.mapNotNull { anyLocal(it) }

    /** Deletes the backup copies (and, after the system said yes, the phone copies are already gone). */
    fun deleteBackup(items: List<RemoteFile> = pending, alsoPhone: Boolean = false) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            deleting = true
            if (alsoPhone && android.os.Build.VERSION.SDK_INT < 30) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { phoneFiles(items).forEach { it.delete() } }
            }
            val n = runCatching { deleter.delete(items) }.getOrDefault(0)
            note = if (n == items.size) "${BanglaFormat.count(n.toLong())} ফাইল মুছে ফেলা হয়েছে।"
            else "${BanglaFormat.count(n.toLong())} ফাইল মুছেছে, বাকিগুলো মোছা গেল না। নেট দেখে আবার চেষ্টা করুন।"
            selected.clear()
            pending = emptyList()
            deleting = false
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(startSource: String? = null, onChats: () -> Unit = {}, vm: FilesViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    remember(startSource) { if (startSource != null) vm.source = Source.entries.firstOrNull { it.name == startSource }; 0 }
    val all by vm.results.collectAsState()
    val list = remember(all, vm.source) { vm.filter(all) }
    var shown by remember(vm.source, vm.query) { mutableIntStateOf(60) }
    var shownDocs by remember(vm.source, vm.query) { mutableIntStateOf(60) }
    var open by remember { mutableStateOf<RemoteFile?>(null) }
    var ask by remember { mutableStateOf<List<RemoteFile>?>(null) }
    val selecting = vm.selected.isNotEmpty()
    val sys = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) vm.deleteBackup(alsoPhone = true)
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun doDelete(items: List<RemoteFile>, alsoPhone: Boolean) {
        if (!alsoPhone) { vm.deleteBackup(items); return }
        vm.setPending(items)
        scope.launch {
            val sender = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                shop.fileboxbd.autobackup.core.media.PhoneDelete.request(ctx, vm.phoneFiles(items))
            }
            if (sender != null) {
                LockState.expectReturn()
                sys.launch(IntentSenderRequest.Builder(sender).build())
            } else {
                vm.deleteBackup(items, alsoPhone = true)
            }
        }
    }
    FbScreen("ফাইল") {
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).padding(8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Body("${BanglaFormat.count(vm.selected.size.toLong())} বাছাই", Modifier.weight(1f).padding(start = 8.dp))
                TextButton(onClick = { vm.selected.clear(); vm.selected.addAll(list.map { it.id }) }) { Text("সব") }
                TextButton(onClick = { vm.selected.clear() }) { Text("বাদ") }
                TextButton(onClick = { ask = all.filter { it.id in vm.selected } }) { Text("মুছুন", color = BrandRed) }
            }
        }
        vm.note?.let { Note(it, Tone.SAFE) { vm.note = null } }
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
            Choice("সব", vm.source == null) { vm.source = null }
            Source.entries.forEach { s -> Choice(s.label, vm.source == s) { vm.source = s } }
        }
        CoverageCard(vm)
        if (vm.source == Source.WHATSAPP) {
            FbCard(onClick = onChats) {
                Body("চ্যাট ব্যাকআপ খুঁজছেন?")
                Muted("এই পাতায় শুধু WhatsApp-এর ছবি, ভিডিও, ভয়েস আর ফাইল। মেসেজের কপি আলাদা থাকে, দিন ধরে। দেখতে এখানে চাপুন।")
            }
        }
        vm.syncNote?.let { Note(it, Tone.SAFE) }
        if (list.isEmpty()) {
            FbCard {
                Body(if (vm.query.isBlank()) "এখানে এখনো কোনো ফাইল নেই।" else "এই নামে কিছু পাওয়া যায়নি।")
                Muted("ব্যাকআপ হওয়া ফাইল এখানে আসে। অন্য ফোনের ব্যাকআপ দেখতে তালিকা হালনাগাদ করুন।")
            }
        }
        val (pics, others) = remember(list) { list.partition(::isPicture) }
        if (pics.isNotEmpty()) {
            Muted("${BanglaFormat.count(pics.size.toLong())} ছবি ও ভিডিও। দেখতে চাপুন।")
            pics.take(shown).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { r ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            ThumbBox(
                                key = "f:${r.id}", name = r.path,
                                modifier = Modifier.fillMaxSize().combinedClickable(
                                    onClick = { if (selecting) vm.toggle(r) else open = r },
                                    onLongClick = { vm.toggle(r) },
                                ),
                                contentDescription = sourceOfPath(r.path).label + ", " + BanglaFormat.date(r.mtime * 1000),
                            ) { vm.thumb(r) }
                            if (r.id in vm.selected) SelectedMark()
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (pics.size > shown) QuietButton("আরও দেখান") { shown += 60 }
        }
        if (others.isNotEmpty()) {
            Muted("${BanglaFormat.count(others.size.toLong())} ${if (vm.source == Source.GALLERY) "অডিও" else "ডকুমেন্ট ও ফাইল"}। দেখতে চাপুন।")
            others.take(shownDocs).forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(if (r.id in vm.selected) c.folders[1] else c.card)
                        .combinedClickable(onClick = { if (selecting) vm.toggle(r) else open = r }, onLongClick = { vm.toggle(r) })
                        .heightIn(min = 64.dp).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ThumbBox("f:${r.id}", r.path, Modifier.size(56.dp)) { vm.thumb(r) }
                    Column(Modifier.weight(1f)) {
                        Body(r.name)
                        Muted(r.name.substringAfterLast('.', "").uppercase().let { if (it.isEmpty() || it.length > 5) "" else "$it · " } + BanglaFormat.size(r.size) + (if (r.mtime > 0) " · " + BanglaFormat.date(r.mtime * 1000) else ""))
                    }
                }
            }
            if (others.size > shownDocs) QuietButton("আরও দেখান") { shownDocs += 60 }
        }
        QuietButton(if (vm.syncing) "হালনাগাদ হচ্ছে…" else "Telegram থেকে তালিকা হালনাগাদ", enabled = !vm.syncing) { vm.refreshIndex() }
        Muted("নামানো ফাইল যায় Download/FileBox Restore ফোল্ডারে।")
    }
    val onOpen = { f: File -> if (!openFile(ctx, f)) android.widget.Toast.makeText(ctx, "এই ফাইল খোলার মতো অ্যাপ ফোনে নেই।", android.widget.Toast.LENGTH_LONG).show() }
    open?.let { r ->
        if (mediaTypeOf(r.path) == MediaType.DOC) {
            DocViewer(vm, r, onOpen = onOpen, onDelete = { ask = listOf(r); open = null }) { open = null }
        } else {
            Preview(vm, r, onOpen = onOpen, onDelete = { ask = listOf(r); open = null }) { open = null }
        }
    }
    ask?.let { items ->
        val onPhone = vm.phoneFiles(items).isNotEmpty()
        DeleteDialog(items.size, onPhone, onBackup = { doDelete(items, false); ask = null }, onBoth = { doDelete(items, true); ask = null }) { ask = null }
    }
}

/** Says plainly how many files the phone has, how many are up, and what the rest wait for. */
@Composable
private fun CoverageCard(vm: FilesViewModel) {
    val phone by vm.onPhone.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.count(first = true)
        while (true) {
            kotlinx.coroutines.delay(15_000)
            vm.count(first = false)
        }
    }
    val wa = vm.waCoverage ?: Coverage(0, 0)
    val cov = when (val s = vm.source) {
        null -> Coverage(phone.values.sumOf { it.total } + wa.total, phone.values.sumOf { it.up } + wa.up)
        Source.WHATSAPP -> wa
        else -> phone[s] ?: Coverage(0, 0)
    }
    FbCard {
        if (vm.counting) {
            Muted("ফোনের সব ফাইল গোনা হচ্ছে…")
            return@FbCard
        }
        Body("ফোনে ${BanglaFormat.count(cov.total.toLong())}, উঠেছে ${BanglaFormat.count(cov.up.toLong())}, বাকি ${BanglaFormat.count(cov.left.toLong())}")
        if (cov.total > 0) LinearProgressIndicator(progress = { cov.up.toFloat() / cov.total }, color = if (cov.left == 0) Safe else BrandRed, modifier = Modifier.fillMaxWidth())
        if (cov.left == 0) {
            Text("কিছুই বাকি নেই।", color = Safe, style = MaterialTheme.typography.bodyMedium)
        } else {
            vm.why?.let { Muted(it) }
            QuietButton("বাকিগুলো এখনই তুলুন") { vm.sendAll() }
        }
        if (vm.source == Source.GALLERY) Muted("WhatsApp-এর ছবি এই হিসাবে নেই, সেগুলো WhatsApp ফোল্ডারে। ফোনের গ্যালারি দুটো একসঙ্গে গোনে।")
    }
}

@Composable
private fun Preview(vm: FilesViewModel, r: RemoteFile, onOpen: (File) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalFileBoxColors.current
    val f = vm.fetches[r.id]
    val local = remember(r.id) { vm.localOf(r) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(sourceOfPath(r.path).label, style = MaterialTheme.typography.titleLarge, color = c.text)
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
                is Fetch.Done -> Text("নামানো হয়েছে: Download/FileBox Restore ফোল্ডারে।", color = Safe, style = MaterialTheme.typography.bodySmall)
                Fetch.Failed -> Text("নামানো গেল না। আবার চেষ্টা করুন।", color = BrandRed, style = MaterialTheme.typography.bodySmall)
                null -> Unit
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = onDelete) { Text("মুছুন", color = BrandRed) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("বন্ধ", color = c.text) }
                when (f) {
                    is Fetch.Done -> TextButton(onClick = { onOpen(f.file) }) { Text("খুলুন", color = BrandRed) }
                    is Fetch.Running -> TextButton(onClick = {}, enabled = false) { Text("নামছে…") }
                    else -> if (local != null) TextButton(onClick = { onOpen(local) }) { Text("খুলুন", color = BrandRed) } else TextButton(onClick = { vm.fetch(r) }) { Text("ফোনে নামান", color = BrandRed) }
                }
            }
        }
    }
}

@Composable
private fun DeleteDialog(count: Int, onPhone: Boolean, onBackup: () -> Unit, onBoth: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalFileBoxColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "এই ফাইলটা মুছবেন?" else "${BanglaFormat.count(count.toLong())} ফাইল মুছবেন?") },
        text = {
            Text(
                if (onPhone) "\"ব্যাকআপ থেকে\" চাপলে শুধু আপনার Telegram-এর কপি মুছবে, ফোনেরটা থাকবে, আর এটা আর ওঠানো হবে না। " +
                    "\"দুই জায়গা থেকে\" চাপলে ফোন থেকেও মুছবে। মোছা ফাইল আর ফেরানো যাবে না।"
                else "আপনার Telegram-এর ব্যাকআপ থেকে মুছে যাবে। ফোনে এর কোনো কপি নেই, তাই আর ফেরানো যাবে না।",
            )
        },
        confirmButton = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                TextButton(onClick = onBackup) { Text("ব্যাকআপ থেকে মুছুন", color = BrandRed) }
                if (onPhone) TextButton(onClick = onBoth) { Text("দুই জায়গা থেকে মুছুন", color = BrandRed) }
                TextButton(onClick = onDismiss) { Text("না", color = c.text) }
            }
        },
    )
}

@Composable
private fun SelectedMark() {
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x66C8021C)),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { Icon(FbIcons.CheckCircle, contentDescription = "বাছাই করা", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(32.dp)) }
}

private fun openFile(ctx: android.content.Context, file: File): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    LockState.expectReturn()
}.isSuccess
