package shop.fileboxbd.autobackup.feature.files

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.apps.AppBackup
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.DocText
import shop.fileboxbd.autobackup.core.media.PdfPages
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.feature.home.gb
import java.io.File
import javax.inject.Inject

@HiltViewModel
class DocViewModel @Inject constructor(val shelf: Shelf, private val apps: AppBackup) : ViewModel() {
    val item: Item? = shelf.open.getOrNull(shelf.at)
    var file by mutableStateOf<File?>(null); private set
    var part by mutableStateOf<Float?>(null); private set
    var failed by mutableStateOf(false); private set
    /** Kinds that can be shown here are fetched at once; the rest wait for a tap. */
    val readable = item != null && (Thumbs.isPdf(item.name) || item.name.substringAfterLast('.').lowercase() in setOf("txt", "csv", "docx", "pptx", "xlsx", "odt"))

    init { if (item != null && readable && item.size <= BIG) load() }

    fun load(then: (File) -> Unit = {}) {
        val i = item ?: return
        file?.let { then(it); return }
        if (part != null) return
        viewModelScope.launch {
            failed = false
            part = 0f
            try {
                file = shelf.actions.get(i) { part = it }.also(then)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
            part = null
        }
    }

    fun install(f: File) = viewModelScope.launch { runCatching { apps.install(f) }.onFailure { shelf.said = "ইনস্টল শুরু করা গেল না।" } }.let { }

    private companion object { const val BIG = 30L * 1024 * 1024 }
}

/** A document, app or any other file. Opens here when it can, without saving it to the phone first. */
@Composable
fun DocScreen(onBack: () -> Unit, vm: DocViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val i = vm.item
    if (i == null) { LaunchedEffect(Unit) { onBack() }; return }
    val shelf = vm.shelf
    var ask by remember { mutableStateOf(false) }
    val app = i.name.endsWith(".apk", true) || i.name.endsWith(".apks", true)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead(i.name, gb(i.size) + if (i.time > 0) ", " + BanglaFormat.date(i.time) else "", onBack)
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)) {
            val f = vm.file
            when {
                vm.part != null -> Middle { Body("খোলা হচ্ছে"); Bar(vm.part ?: 0f) }
                vm.failed -> Middle { Body("ফাইলটা আনা গেল না। নেট দেখে আবার চেষ্টা করুন।"); Btn("আবার চেষ্টা করুন", modifier = Modifier, small = true) { vm.load() } }
                f != null && vm.readable -> DocBody(f)
                else -> Middle {
                    ExtMark(i.name, 78.dp)
                    T(i.name, 16, Semi, align = TextAlign.Center)
                    Muted(if (app) "অ্যাপের ফাইল। নামিয়ে সরাসরি ইনস্টল করা যায়।" else if (vm.readable) "ফাইলটা বড়, ${gb(i.size)}।" else "এই ধরনের ফাইল এখানে দেখানো যায় না।")
                    if (app) Btn("ইনস্টল করুন", icon = FbIcons.Apps, modifier = Modifier, small = true) { vm.load { vm.install(it) } }
                    else if (vm.readable) Btn("তবু এখানে খুলুন", modifier = Modifier, small = true) { vm.load() }
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (c.dark) Color(0xFF2A2C33) else Ink).padding(horizontal = 8.dp, vertical = 5.dp)) {
            BarButton(FbIcons.Out, "অন্য অ্যাপে") { vm.load { f -> if (!shelf.actions.open(f)) shelf.said = "এই ফাইল খোলার মতো অ্যাপ ফোনে নেই।" } }
            BarButton(FbIcons.Down, "নামান", enabled = i.remote != null) { shelf.download(listOf(i)) }
            BarButton(FbIcons.Share, "শেয়ার") { shelf.share(listOf(i)) }
            BarButton(FbIcons.Trash, "মুছুন", enabled = i.remote != null) { ask = true }
        }
        ActionBar(shelf)
    }
    if (ask) DeleteAsk(listOf(i), onNo = { ask = false }) { ask = false; shelf.delete(listOf(i)); onBack() }
}

@Composable
private fun Middle(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally, content,
)

@Composable
private fun DocBody(file: File) {
    if (Thumbs.isPdf(file.name)) {
        val pdf by produceState<Result<PdfPages>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfPages(file) } } }
        val p = pdf
        when {
            p == null -> Middle { BusyBar() }
            p.isFailure -> Middle { Body("এই PDF এখানে দেখানো যাচ্ছে না, পাসওয়ার্ড দেওয়া থাকতে পারে। \"অন্য অ্যাপে\" চেপে খুলুন।") }
            else -> Pages(p.getOrThrow())
        }
        return
    }
    val text by produceState<Result<String?>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { DocText.read(file) } } }
    val t = text
    val words = t?.getOrNull()
    when {
        t == null -> Middle { BusyBar() }
        words == null -> Middle { Body("ভেতরে পড়ার মতো লেখা পাওয়া যায়নি। \"অন্য অ্যাপে\" চেপে খুলুন।") }
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Muted("ভেতরের লেখাটুকু দেখানো হচ্ছে। ছবি আর সাজসহ দেখতে \"অন্য অ্যাপে\" চাপুন।")
            T(words, 16, height = 1.6)
        }
    }
}

@Composable
private fun Pages(pdf: PdfPages) {
    DisposableEffect(pdf) { onDispose { pdf.close() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(pdf.count) { i ->
            val page by produceState<Bitmap?>(null, pdf, i) { value = withContext(Dispatchers.IO) { runCatching { pdf.render(i, 1240) }.getOrNull() } }
            val b = page
            if (b == null) Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
            else Image(remember(b) { b.asImageBitmap() }, "পাতা " + BanglaFormat.number(i + 1L), Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
        }
    }
}
