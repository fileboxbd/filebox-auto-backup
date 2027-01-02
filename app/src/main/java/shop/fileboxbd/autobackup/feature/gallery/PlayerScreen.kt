package shop.fileboxbd.autobackup.feature.gallery

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.feature.files.ActionBar
import shop.fileboxbd.autobackup.feature.files.Shelf
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.telegram.TdClient
import shop.fileboxbd.autobackup.telegram.TdStream
import javax.inject.Inject

/** Plays from the phone when the file is here, else straight from Telegram without downloading first. */
@OptIn(UnstableApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(@ApplicationContext private val ctx: Context, val shelf: Shelf, private val td: TdClient) : ViewModel() {
    val list: List<Item> = shelf.open.filter { it.type == MediaType.VIDEO || it.type == MediaType.AUDIO }
    var at by mutableIntStateOf(list.indexOfFirst { it.key == shelf.open.getOrNull(shelf.at)?.key }.coerceAtLeast(0)); private set
    var playing by mutableStateOf(false); private set
    var waiting by mutableStateOf(true); private set
    var error by mutableStateOf<String?>(null); private set
    var pos by mutableLongStateOf(0L)
    var length by mutableLongStateOf(0L); private set
    var ratio by mutableFloatStateOf(16f / 9f); private set
    var here by mutableStateOf(false); private set
    var speed by mutableIntStateOf(1); private set
    private val phone = DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx))
    private val telegram = DefaultMediaSourceFactory(TdStream.Factory(td))

    val player: ExoPlayer = ExoPlayer.Builder(ctx).setHandleAudioBecomingNoisy(true)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(p: Boolean) { playing = p }
                override fun onPlaybackStateChanged(s: Int) {
                    waiting = s == Player.STATE_BUFFERING
                    length = duration.coerceAtLeast(0)
                    if (s == Player.STATE_ENDED && at < list.lastIndex) play(at + 1)
                }
                override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0 && v.height > 0) ratio = v.width * v.pixelWidthHeightRatio / v.height }
                override fun onPlayerError(e: PlaybackException) {
                    waiting = false
                    error = if (e.errorCode in 2000..2999) "নেট ধীর, আনা যাচ্ছে না। আবার চাপুন।" else "এই ফাইলটা এখানে চালানো যাচ্ছে না। নামিয়ে অন্য অ্যাপে চালান।"
                }
            })
        }

    init {
        if (list.isNotEmpty()) play(at)
        viewModelScope.launch { while (true) { if (playing) pos = player.currentPosition; delay(300) } }
    }

    fun play(n: Int) {
        at = n
        error = null
        pos = 0
        length = 0
        waiting = true
        viewModelScope.launch {
            val i = list[n]
            val f = withContext(Dispatchers.IO) { shelf.lib.sameFile(i) }
            here = f != null
            val r = i.remote
            val src = when {
                f != null -> phone.createMediaSource(MediaItem.fromUri(Uri.fromFile(f)))
                r != null -> telegram.createMediaSource(MediaItem.fromUri(TdStream.uri(r.chatId, r.ids())))
                else -> { error = "ফাইলটা আর ফোনে নেই।"; waiting = false; return@launch }
            }
            player.setMediaSource(src)
            player.prepare()
            player.play()
        }
    }

    fun flip() { if (error != null) play(at) else if (player.isPlaying) player.pause() else player.play() }
    fun seek(ms: Long) { pos = ms; player.seekTo(ms) }
    fun pickSpeed(n: Int) { speed = n; player.setPlaybackSpeed(SPEEDS[n]) }
    override fun onCleared() = player.release()

    companion object { val SPEEDS = listOf(0.5f, 1f, 1.5f, 2f) }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return BanglaFormat.digits(if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60))
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(onBack: () -> Unit, vm: PlayerViewModel = hiltViewModel()) {
    shop.fileboxbd.autobackup.core.theme.NightPages.Here()
    if (vm.list.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val i = vm.list[vm.at]
    val view = LocalView.current
    DisposableEffect(vm.playing) { view.keepScreenOn = vm.playing; onDispose { view.keepScreenOn = false } }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.player.pause() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    var full by remember { mutableStateOf(false) }
    val act = activity()
    DisposableEffect(full) {
        val w = act?.window
        if (w != null) androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply {
            if (full) { systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
            else show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        act?.requestedOrientation = if (full && vm.ratio > 1f) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { act?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    androidx.activity.compose.BackHandler(full) { full = false }
    val controls: @Composable () -> Unit = {
        Column {
            Slider(
                value = if (vm.length > 0) (vm.pos.toFloat() / vm.length).coerceIn(0f, 1f) else 0f, onValueChange = { if (vm.length > 0) vm.seek((it * vm.length).toLong()) },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFFF5A6B), inactiveTrackColor = Color(0xFF34373F)),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(clock(vm.pos), 14, color = NightMuted, modifier = Modifier.weight(1f))
                if (i.type == MediaType.VIDEO) T(if (full) "ছোট করুন" else "পুরো স্ক্রিন", 14, Semi, Color.White, Modifier.clip(RoundedCornerShape(10.dp)).clickable { full = !full }.padding(horizontal = 12.dp, vertical = 8.dp))
                T(clock(vm.length), 14, color = NightMuted, modifier = Modifier.weight(1f), align = TextAlign.End)
            }
        }
    }
    if (full) {
        var bar by remember { mutableStateOf(true) }
        LaunchedEffect(bar, vm.playing) { if (bar && vm.playing) { delay(3500); bar = false } }
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { bar = !bar } }) {
            Picture(vm, Modifier.fillMaxSize())
            if (bar || !vm.playing) {
                PlayButton(vm, Modifier.align(Alignment.Center))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x88000000)).padding(horizontal = 24.dp, vertical = 8.dp)) { controls() }
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(Night).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DarkHead(i.name, gb(i.size) + if (vm.here) ", ফোন থেকে চলছে" else ", না নামিয়েই চলছে", onBack) {
            if (i.remote != null) SquareButton(FbIcons.Down, "নামান", NightSoft, Color.White) { vm.shelf.download(listOf(i)) }
        }
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            if (i.type == MediaType.VIDEO) Picture(vm, Modifier.fillMaxWidth().aspectRatio(vm.ratio.coerceIn(0.8f, 2.4f)))
            else Box(Modifier.fillMaxWidth().height(190.dp).background(NightSoft), contentAlignment = Alignment.TopCenter) { Icon(FbIcons.Music, null, tint = NightMuted, modifier = Modifier.padding(top = 18.dp).size(34.dp)) }
            PlayButton(vm, Modifier)
        }
        vm.error?.let { Note(it) }
        controls()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("0.5x", "1x", "1.5x", "2x").forEachIndexed { n, t ->
                Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(if (vm.speed == n) Color.White else NightSoft).clickable(role = Role.Button) { vm.pickSpeed(n) }, contentAlignment = Alignment.Center) {
                    T(BanglaFormat.digits(t), 15, Semi, if (vm.speed == n) Color.Black else Color.White)
                }
            }
        }
        if (vm.at < vm.list.lastIndex) Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1E23)).padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            T("এরপর চলবে", 15, Bold, Color.White)
            LazyColumn {
                itemsIndexed(vm.list.drop(vm.at + 1).take(100)) { n, x ->
                    Row(Modifier.fillMaxWidth().clickable { vm.play(vm.at + 1 + n) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ThumbBox(x.key, x.path, Modifier.size(46.dp)) { vm.shelf.lib.thumb(x) }
                        Column(Modifier.weight(1f)) { T(x.name, 15, Semi, Color.White, lines = 1); T(gb(x.size), 13, color = NightMuted) }
                    }
                }
            }
        } else Spacer(Modifier.weight(1f))
        ActionBar(vm.shelf)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Picture(vm: PlayerViewModel, m: Modifier) = AndroidView(
    factory = { PlayerView(it).apply { useController = false; player = vm.player; layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) } },
    update = { it.player = vm.player }, onRelease = { it.player = null }, modifier = m,
)

@Composable
private fun PlayButton(vm: PlayerViewModel, m: Modifier) {
    Box(m.size(74.dp).clip(CircleShape).background(if (vm.playing) Color(0x55000000) else Color.White).clickable(role = Role.Button) { vm.flip() }, contentAlignment = Alignment.Center) {
        when {
            vm.waiting && vm.error == null -> CircularProgressIndicator(color = if (vm.playing) Color.White else shop.fileboxbd.autobackup.core.theme.BrandRed, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
            vm.playing -> Icon(FbIcons.PauseSolid, "থামান", tint = Color(0xCCFFFFFF), modifier = Modifier.size(34.dp))
            else -> Icon(FbIcons.Play, "চালান", tint = shop.fileboxbd.autobackup.core.theme.BrandRed, modifier = Modifier.size(36.dp))
        }
    }
}
