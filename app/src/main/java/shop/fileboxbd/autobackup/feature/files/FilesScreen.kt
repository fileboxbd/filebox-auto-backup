package shop.fileboxbd.autobackup.feature.files

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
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
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.restore.FileFetch
import shop.fileboxbd.autobackup.telegram.IndexSync
import java.io.File
import javax.inject.Inject

enum class FileType(val label: String) { ALL("সব"), PHOTO("ছবি"), VIDEO("ভিডিও"), DOC("ডকুমেন্ট"), OTHER("অন্যান্য") }

fun typeOf(path: String): FileType = when (path.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "heic", "heif", "webp", "gif" -> FileType.PHOTO
    "mp4", "mkv", "mov", "3gp", "webm", "avi" -> FileType.VIDEO
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv" -> FileType.DOC
    else -> FileType.OTHER
}

enum class When(val label: String, val days: Long?) { ANY("যেকোনো সময়", null), WEEK("এই সপ্তাহ", 7), MONTH("৩০ দিন", 30), YEAR("এক বছর", 365) }

sealed interface Fetch {
    data class Running(val p: Float) : Fetch
    data class Done(val file: File) : Fetch
    data object Failed : Fetch
}

/** Screen 04 without the text-in-pictures search, which comes in the second update. */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class FilesViewModel @Inject constructor(
    private val dao: RemoteFileDao,
    private val sync: IndexSync,
    private val fetcher: FileFetch,
) : ViewModel() {
    private val q = MutableStateFlow("")
    var query by mutableStateOf("")
        private set
    var type by mutableStateOf(FileType.ALL)
    var period by mutableStateOf(When.ANY)
    var syncing by mutableStateOf(false); private set
    var syncNote by mutableStateOf<String?>(null); private set
    val fetches = mutableStateMapOf<Long, Fetch>()
    val results = q.debounce(250).flatMapLatest { dao.search(it, 400) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (sync.lastSync() == null && dao.count() == 0) refreshIndex()
        }
    }

    fun setQuery(s: String) {
        query = s
        q.value = s.trim()
    }

    fun filter(list: List<RemoteFile>): List<RemoteFile> {
        val now = System.currentTimeMillis() / 1000
        return list.filter { r ->
            (type == FileType.ALL || typeOf(r.path) == type) &&
                (period.days == null || r.mtime > now - period.days!! * 86400)
        }
    }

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(startType: String? = null, vm: FilesViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    val all by vm.results.collectAsState()
    val list = vm.filter(all)
    FbScreen("ফাইল") {
        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::setQuery,
            leadingIcon = { Icon(FbIcons.Search, contentDescription = null) },
            placeholder = { Text("নাম বা ফোল্ডার দিয়ে খুঁজুন") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FileType.entries.forEach { t -> Choice(t.label, vm.type == t) { vm.type = t } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            When.entries.forEach { w -> Choice(w.label, vm.period == w) { vm.period = w } }
        }
        vm.syncNote?.let { Note(it, Tone.SAFE) }
        if (list.isEmpty()) {
            FbCard {
                Body(if (vm.query.isBlank()) "এখনো কোনো ফাইল তালিকায় নেই।" else "এই নামে কিছু পাওয়া যায়নি।")
                Muted("ব্যাকআপ হওয়া ফাইল এখানে আসে। অন্য ফোনের ব্যাকআপ দেখতে তালিকা হালনাগাদ করুন।")
            }
        }
        list.take(200).forEach { r ->
            val f = vm.fetches[r.id]
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card)
                    .clickable { if (f is Fetch.Done) open(ctx, f.file) else vm.fetch(r) }
                    .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Body(r.name)
                Muted(
                    r.path.substringBeforeLast('/', "").ifEmpty { "/" } + " · " + BanglaFormat.size(r.size) +
                        (if (r.mtime > 0) " · " + BanglaFormat.date(r.mtime * 1000) else ""),
                )
                when (f) {
                    is Fetch.Running -> LinearProgressIndicator(progress = { f.p }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                    is Fetch.Done -> Text("নামানো হয়েছে, মিলিয়ে দেখা। খুলতে চাপুন।", color = Safe, style = MaterialTheme.typography.bodySmall)
                    Fetch.Failed -> Text("নামানো গেল না। আবার চাপুন।", color = BrandRed, style = MaterialTheme.typography.bodySmall)
                    null -> Text("নামাতে চাপুন", color = BrandRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        QuietButton(if (vm.syncing) "হালনাগাদ হচ্ছে…" else "Telegram থেকে তালিকা হালনাগাদ", enabled = !vm.syncing) { vm.refreshIndex() }
        Muted("নামানো ফাইল যায় Download/FileBox Restore ফোল্ডারে।")
    }
}

private fun open(ctx: android.content.Context, file: File) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    LockState.expectReturn()
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
