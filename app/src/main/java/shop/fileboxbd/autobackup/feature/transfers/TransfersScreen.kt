package shop.fileboxbd.autobackup.feature.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.ThumbBox
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.kindLabel
import shop.fileboxbd.autobackup.core.media.sourceOfKind
import androidx.compose.foundation.layout.size
import shop.fileboxbd.autobackup.core.ui.DarkButton
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FileState
import shop.fileboxbd.autobackup.data.db.KindCount
import shop.fileboxbd.autobackup.data.db.LocalFile
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.engine.Scheduler
import javax.inject.Inject

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val files: FileDao,
    private val scheduler: Scheduler,
    folders: shop.fileboxbd.autobackup.data.db.FolderDao,
) : ViewModel() {
    val folders = folders.watch().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val states = files.watchStates().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<KindCount>())
    val problems = files.watchProblems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<LocalFile>())
    val recent = files.watchRecent(10).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<LocalFile>())
    val current = Progress.current
    val paused = Progress.paused

    fun pauseOrResume() {
        val p = !Progress.paused.value
        Progress.setPaused(p)
        if (!p) scheduler.runNow()
    }

    fun retry() {
        viewModelScope.launch {
            files.retryProblems()
            Progress.setPaused(false)
            scheduler.runNow()
        }
    }
}

/** A stuck file's reason in plain words (screen 10). */
fun reasonOf(f: LocalFile): String {
    val e = f.lastError?.lowercase() ?: ""
    return when {
        e == "flood" -> "Telegram একটু থামতে বলেছে"
        e == "proof" -> "মিলিয়ে দেখার সময় মেলেনি, আবার উঠবে"
        "size check" in e -> "ওঠার পর মাপ মেলেনি"
        "changed" in e -> "ওঠার সময় ফাইলটা বদলাচ্ছিল"
        "eacces" in e || "permission" in e || "busy" in e || "ebusy" in e -> "অন্য অ্যাপে খোলা ছিল"
        "network" in e || "timeout" in e || "connection" in e || "socket" in e || "unreachable" in e -> "নেট কেটে গিয়েছিল"
        "space" in e || "enospc" in e -> "ফোনে জায়গা কম ছিল"
        else -> "উঠতে পারেনি, আবার চেষ্টা হবে"
    }
}

@Composable
fun TransfersScreen(onBack: () -> Unit, vm: TransfersViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val states by vm.states.collectAsState()
    val problems by vm.problems.collectAsState()
    val recent by vm.recent.collectAsState()
    val current by vm.current.collectAsState()
    val paused by vm.paused.collectAsState()
    val folderList by vm.folders.collectAsState()
    val byId = folderList.associateBy { it.id }
    fun n(vararg s: String) = states.filter { it.kind in s }.sumOf { it.count }.toLong()
    val done = n(FileState.VERIFIED)
    val stuck = n(FileState.STUCK, FileState.RETRY_WAIT)
    val waiting = n(FileState.FOUND, FileState.HASHED, FileState.QUEUED, FileState.UPLOADING, FileState.CHANGED)
    val total = done + stuck + waiting

    FbScreen("ট্রান্সফার", onBack = onBack, action = {
        if (waiting + stuck > 0) DarkButton(if (paused) "চালু করুন" else "থামান") { vm.pauseOrResume() }
    }) {
        Text(
            "${BanglaFormat.count(total)}র মধ্যে ${BanglaFormat.count(done)}",
            style = MaterialTheme.typography.headlineMedium, color = c.text,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("উঠেছে", done, Safe, Modifier.weight(1f))
            Stat("আটকেছে", stuck, Warning, Modifier.weight(1f))
            Stat("লাইনে", waiting, c.textMuted, Modifier.weight(1f))
        }
        val cur = current
        if (cur != null) {
            FbCard {
                Muted("এখন উঠছে")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThumbBox("l:" + cur.path, cur.name, Modifier.size(56.dp)) { if (cur.path.isEmpty()) null else Thumbs.local(java.io.File(cur.path)) }
                    Column(Modifier.weight(1f)) {
                        Body(if (cur.kind.isEmpty()) cur.name else sourceOfKind(cur.kind).label)
                        Muted(cur.name)
                    }
                    Muted(BanglaFormat.size(cur.size))
                }
                LinearProgressIndicator(
                    progress = { cur.fraction },
                    color = BrandRed,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Muted(BanglaFormat.percent((cur.fraction * 100).toInt()))
            }
        } else if (paused) {
            FbCard { Body("থামানো আছে। \"চালু করুন\" চাপলে আবার উঠবে।") }
        }
        Muted("নেট গেলে যেখানে থেমেছে, সেখান থেকেই আবার উঠবে।")
        if (problems.isNotEmpty()) {
            FbCard {
                Title("${BanglaFormat.count(problems.size.toLong())} ফাইল আটকে গেছে")
                problems.take(8).forEach { f ->
                    FileRow(f, byId[f.folderId]) { Text(reasonOf(f), style = MaterialTheme.typography.bodySmall, color = Warning) }
                }
                PrimaryButton(if (problems.size == 2) "এই দুটি আবার পাঠান" else "এগুলো আবার পাঠান") { vm.retry() }
            }
        }
        if (recent.isNotEmpty()) {
            FbCard {
                Title("এইমাত্র উঠেছে")
                recent.forEach { f -> FileRow(f, byId[f.folderId]) { Muted(BanglaFormat.size(f.size)) } }
            }
        }
    }
}

@Composable
private fun Stat(label: String, n: Long, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val c = LocalFileBoxColors.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(c.card).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Text(BanglaFormat.number(n), style = MaterialTheme.typography.titleLarge, color = color)
    }
}

/** A file shown by its picture and its folder, with the file name small under it. */
@Composable
private fun FileRow(f: LocalFile, folder: shop.fileboxbd.autobackup.data.db.SourceFolder?, extra: @Composable () -> Unit) {
    val name = f.relPath.substringAfterLast('/')
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val file = folder?.let { java.io.File(it.path, f.relPath) }
        ThumbBox("t:${f.id}", name, Modifier.size(48.dp)) { file?.takeIf { it.isFile }?.let { Thumbs.local(it) } }
        Column(Modifier.weight(1f)) {
            Body(folder?.let { kindLabel(it.kind, it.path) } ?: "ফাইল")
            Text(name, style = MaterialTheme.typography.bodySmall, color = LocalFileBoxColors.current.textMuted, maxLines = 1)
            extra()
        }
    }
}
