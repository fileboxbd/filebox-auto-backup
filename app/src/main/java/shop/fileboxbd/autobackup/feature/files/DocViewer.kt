package shop.fileboxbd.autobackup.feature.files

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.DocText
import shop.fileboxbd.autobackup.core.media.PdfPages
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.data.index.RemoteFile
import java.io.File

/** A document opens right here, without first saving it to the phone (owner, 2 Jan). */
@Composable
fun DocViewer(vm: FilesViewModel, r: RemoteFile, onOpen: (File) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalFileBoxColors.current
    LaunchedEffect(r.id) { vm.viewDoc(r) }
    val doc = vm.docs[r.id]
    val saved = vm.fetches[r.id]
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(c.background).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(c.card).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(FbIcons.Back, contentDescription = "পেছনে", tint = c.text, modifier = Modifier.size(22.dp)) }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        BanglaFormat.size(r.size) + (if (r.mtime > 0) " · " + BanglaFormat.date(r.mtime * 1000) else ""),
                        style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (doc) {
                    is DocState.Ready -> DocBody(doc.file) { onOpen(doc.file) }
                    is DocState.Loading, null -> Center {
                        Body("খোলা হচ্ছে…")
                        LinearProgressIndicator(progress = { (doc as? DocState.Loading)?.p ?: 0f }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                    }
                    DocState.Big -> Center {
                        Body("ফাইলটা বড়, ${BanglaFormat.size(r.size)}।")
                        PrimaryButton("তবু এখানে খুলুন") { vm.viewDoc(r, evenIfBig = true) }
                    }
                    DocState.Failed -> Center {
                        Body("ফাইলটা আনা গেল না। নেট দেখে আবার চেষ্টা করুন।")
                        PrimaryButton("আবার চেষ্টা করুন") { vm.viewDoc(r, evenIfBig = true) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(c.card).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDelete) { Text("মুছুন", color = BrandRed) }
                Spacer(Modifier.weight(1f))
                if (doc is DocState.Ready) TextButton(onClick = { onOpen(doc.file) }) { Text("অন্য অ্যাপে খুলুন", color = c.text) }
                when (saved) {
                    is Fetch.Running -> TextButton(onClick = {}, enabled = false) { Text("নামছে…") }
                    is Fetch.Done -> Text("নামানো হয়েছে", color = c.textMuted, style = MaterialTheme.typography.bodySmall)
                    else -> TextButton(onClick = { vm.fetch(r) }) { Text(if (saved is Fetch.Failed) "আবার নামান" else "ফোনে নামান", color = BrandRed) }
                }
            }
        }
    }
}

@Composable
private fun DocBody(file: File, onOpen: () -> Unit) {
    val c = LocalFileBoxColors.current
    if (Thumbs.isPdf(file.name)) {
        val pdf by produceState<Result<PdfPages>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfPages(file) } } }
        val p = pdf
        when {
            p == null -> Center { Body("খোলা হচ্ছে…") }
            p.isFailure -> Center {
                Body("এই PDF-টা এখানে দেখানো যাচ্ছে না। পাসওয়ার্ড দেওয়া থাকতে পারে।")
                PrimaryButton("অন্য অ্যাপে খুলুন", onClick = onOpen)
            }
            else -> Pages(p.getOrThrow())
        }
        return
    }
    val text by produceState<Result<String?>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { DocText.read(file) } } }
    val t = text
    val words = t?.getOrNull()
    when {
        t == null -> Center { Body("খোলা হচ্ছে…") }
        words == null -> Center {
            Body("এই ধরনের ফাইল এখানে দেখানো যায় না।")
            PrimaryButton("অন্য অ্যাপে খুলুন", onClick = onOpen)
        }
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Muted("ভেতরের লেখাটুকু দেখানো হচ্ছে। ছবি আর সাজসহ দেখতে \"অন্য অ্যাপে খুলুন\" চাপুন।")
            Text(words, style = MaterialTheme.typography.bodyLarge, color = c.text)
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
            if (b == null) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
            } else {
                val img = remember(b) { b.asImageBitmap() }
                Image(img, contentDescription = "পাতা " + BanglaFormat.number(i + 1L), contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Center(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}
