package shop.fileboxbd.autobackup.feature.gallery

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.feature.files.*
import shop.fileboxbd.autobackup.feature.home.gb
import java.io.File
import javax.inject.Inject

val Night = Color(0xFF101114)
val NightSoft = Color(0xFF2A2C33)
val NightMuted = Color(0xFFC2C6CF)

@HiltViewModel
class ViewerViewModel @Inject constructor(val shelf: Shelf) : ViewModel() {
    val list: List<Item> = shelf.open.filter { it.type == MediaType.PHOTO }
    val start = list.indexOfFirst { it.key == shelf.open.getOrNull(shelf.at)?.key }.coerceAtLeast(0)
    /** Stars change while the page is open. */
    val stars = shelf.lib.remote.map { l -> l.orEmpty().filter { it.remote!!.star }.map { it.key }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    suspend fun picture(i: Item): Bitmap? = withContext(Dispatchers.IO) { runCatching { decode(shelf.actions.get(i)) }.getOrNull() }

    /** Turned the right way up and not larger than the screen can use. */
    private fun decode(f: File): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
            val big = maxOf(info.size.width, info.size.height)
            if (big > MAX) d.setTargetSampleSize(((big + MAX - 1) / MAX).coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else Thumbs.decodeSampled(f.path, MAX / 2)

    private companion object { const val MAX = 2600 }
}

@Composable
fun DarkHead(title: String, sub: String, onBack: () -> Unit, right: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SquareButton(FbIcons.Back, "পেছনে যান", NightSoft, Color.White, onBack)
        Column(Modifier.weight(1f)) {
            T(title, 17, Bold, Color.White, lines = 1)
            T(sub, 13, color = NightMuted, lines = 1)
        }
        right()
    }

@Composable
fun ViewerScreen(onBack: () -> Unit, vm: ViewerViewModel = hiltViewModel()) {
    shop.fileboxbd.autobackup.core.theme.NightPages.Here()
    val shelf = vm.shelf
    if (vm.list.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val pager = rememberPagerState(vm.start) { vm.list.size }
    val i = vm.list[pager.currentPage.coerceIn(vm.list.indices)]
    val stars by vm.stars.collectAsState()
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Night).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DarkHead(i.name, (if (i.time > 0) BanglaFormat.ago(i.time) + ", " else "") + gb(i.size), onBack) {
            if (i.remote != null) SquareButton(if (i.key in stars) FbIcons.StarSolid else FbIcons.Star, "স্টার", NightSoft, if (i.key in stars) Color(0xFFFFC24B) else Color.White) { shelf.star(listOf(i), i.key !in stars) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !zoomed, pageSpacing = 12.dp) { p ->
            Photo(vm, vm.list[p], active = p == pager.currentPage) { zoomed = it }
        }
        val strip = rememberLazyListState(vm.start)
        LaunchedEffect(pager.currentPage) { strip.animateScrollToItem((pager.currentPage - 2).coerceAtLeast(0)) }
        LazyRow(state = strip, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(vm.list, key = { _, x -> x.key }) { n, x ->
                ThumbBox(x.key, x.path, Modifier.size(54.dp).then(if (n == pager.currentPage) Modifier.border(3.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier).clickable { scope.launch { pager.scrollToPage(n) } }) { shelf.lib.thumb(x) }
            }
        }
        val here by produceState(false, i.key) { value = withContext(Dispatchers.IO) { shelf.lib.fileOf(i) != null } }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (i.waiting) Color(0xFF43300C) else Color(0xFF12382A)).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tint = if (i.waiting) Color(0xFFF5B84A) else Color(0xFFB9F0D6)
            Icon(if (i.waiting) FbIcons.Clock else FbIcons.CheckCircle, null, tint = tint, modifier = Modifier.size(21.dp))
            T(if (i.waiting) "ফোনে আছে, এখনো ওঠেনি" else if (here) "Telegram-এ কপি আছে, ফোনেও আছে" else "শুধু Telegram-এ আছে", 14, Semi, tint)
        }
        Row {
            BarButton(FbIcons.Down, "নামান", enabled = i.remote != null) { shelf.download(listOf(i)) }
            BarButton(FbIcons.Share, "শেয়ার") { shelf.share(listOf(i)) }
            BarButton(FbIcons.Folder, "ফোল্ডারে", enabled = i.remote != null) { move = true }
            BarButton(FbIcons.Trash, "মুছুন", enabled = i.remote != null) { ask = true }
        }
        ActionBar(shelf)
    }
    if (ask) DeleteAsk(listOf(i), onNo = { ask = false }) { ask = false; shelf.delete(listOf(i)); onBack() }
    if (move) MoveDialog(shelf, listOf(i)) { move = false }
}

@Composable
private fun Photo(vm: ViewerViewModel, i: Item, active: Boolean, onZoom: (Boolean) -> Unit) {
    var scale by remember(i.key) { mutableFloatStateOf(1f) }
    var x by remember(i.key) { mutableFloatStateOf(0f) }
    var y by remember(i.key) { mutableFloatStateOf(0f) }
    LaunchedEffect(active) { if (!active) { scale = 1f; x = 0f; y = 0f } }
    LaunchedEffect(scale, active) { if (active) onZoom(scale > 1.02f) }
    val small by produceState<Bitmap?>(Thumbs.cached(i.key), i.key) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { vm.shelf.lib.thumb(i, big = false) }.getOrNull() } }
    val full by produceState<Result<Bitmap?>?>(null, i.key, active) { if (value == null && active) value = Result.success(vm.picture(i)) }
    val b = full?.getOrNull() ?: small
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).pointerInput(i.key) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; x = 0f; y = 0f }) }
            .then(if (scale > 1.02f) Modifier.pointerInput(i.key) { detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 6f); x += pan.x; y += pan.y } } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (b != null) Image(b.asImageBitmap(), i.name, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = if (scale > 1f) x else 0f; translationY = if (scale > 1f) y else 0f }, contentScale = ContentScale.Fit)
        if (full == null) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        else if (b == null) T("ছবিটা আনা গেল না। নেট দেখে আবার খুলুন।", 15, Semi, Color.White)
    }
}
