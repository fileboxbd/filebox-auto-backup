package shop.fileboxbd.autobackup.feature.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.BuildConfig
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.license.LicenseGate
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.db.AppDb
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.index.IndexDb
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.telegram.AccountRepo
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.LinkedChats
import shop.fileboxbd.autobackup.telegram.Login
import shop.fileboxbd.autobackup.telegram.Me
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val account: AccountRepo,
    private val auth: AuthRepo,
    private val links: LinkedChats,
    private val db: AppDb,
    private val index: IndexDb,
    val gate: LicenseGate,
    files: FileDao,
) : ViewModel() {
    var me by mutableStateOf<Me?>(null); private set
    var ttl by mutableStateOf<Int?>(null); private set
    var logins by mutableStateOf<List<Login>?>(null); private set
    var linked by mutableIntStateOf(0); private set
    var email by mutableStateOf<String?>(null); private set
    var said by mutableStateOf<String?>(null)
    var good by mutableStateOf(true); private set
    val freeable = files.watchSafeOnPhone().stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    fun load() = viewModelScope.launch {
        linked = links.linked().size
        email = gate.email()
        me = runCatching { account.me() }.getOrNull() ?: me
        ttl = runCatching { account.ttlDays() }.getOrNull() ?: ttl
        logins = runCatching { account.logins() }.getOrNull() ?: logins
    }.let { }

    fun keepFor(months: Int) = viewModelScope.launch {
        good = runCatching { account.setTtlMonths(months) }.isSuccess
        said = if (good) "ঠিক আছে। ${nf(months)} মাস না ঢুকলে তবেই Telegram অ্যাকাউন্ট মুছবে।" else "বদলানো গেল না। নেট দেখে আবার চেষ্টা করুন।"
        ttl = runCatching { account.ttlDays() }.getOrNull() ?: ttl
    }.let { }

    fun end(l: Login) = viewModelScope.launch {
        val r = runCatching { account.end(l.id) }
        good = r.isSuccess
        said = if (good) "\"${l.device}\" থেকে বের করা হয়েছে।" else "এখন বের করা গেল না। নতুন লগইনের পর Telegram একদিন অপেক্ষা করায়, কাল আবার চেষ্টা করুন।"
        logins = runCatching { account.logins() }.getOrNull() ?: logins
    }.let { }

    /** Telegram's copies stay. The list on this phone goes too, so the next account starts clean. */
    fun logOut() = viewModelScope.launch {
        runCatching { auth.logOut() }
        account.forget()
        withContext(Dispatchers.IO) { db.clearAllTables(); index.remoteFiles().clear() }
    }.let { }
}

/** 183 or 365 days to the nearest choice of 6, 12, 18, 24 months. */
fun ttlChoice(days: Int): Int = listOf(6, 12, 18, 24).minByOrNull { kotlin.math.abs(it * 30.44 - days) }!!

@Composable
fun MoreScreen(go: (String) -> Unit, vm: AccountViewModel = hiltViewModel()) {
    OnResume { vm.load() }
    val free by vm.freeable.collectAsState()
    FbScreen("আরও", sub = "FileBox Auto Backup") {
        vm.said?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.said = null } }
        if (vm.ttl?.let { ttlChoice(it) < 24 } == true) FbCard(background = Tint.AMBER.back, gap = 10) {
            T("অ্যাকাউন্টের মেয়াদ বাড়ান", 16, Bold, Tint.AMBER.front)
            Body("অনেক দিন না ঢুকলে Telegram নিজেই অ্যাকাউন্ট মুছে দেয়, সঙ্গে ব্যাকআপও যায়।")
            Btn("২৪ মাস করুন", small = true) { vm.keepFor(24) }
        }
        SectionHead("ব্যাকআপ")
        RowsCard {
            RowItem(FbIcons.Sync, Tint.RED, "ব্যাকআপ সেন্টার", "কী, কখন উঠবে", onClick = { go("center") })
            RowItem(FbIcons.Down, Tint.BLUE, "সব ফেরত আনুন", "নতুন ফোন বা রিসেটের পর", onClick = { go("newphone") })
            RowItem(FbIcons.Link, Tint.VIOLET, "Telegram গ্রুপের ফাইল", if (vm.linked > 0) "${nf(vm.linked)}টা যোগ করা আছে" else "গ্রুপ আর চ্যানেলের ফাইল দেখুন", last = true, onClick = { go("linked") })
        }
        SectionHead("নিরাপত্তা")
        RowsCard {
            RowItem(FbIcons.Papers, Tint.AMBER, "জরুরি কাগজ", "NID, পাসপোর্ট, PIN দিয়ে তালা", onClick = { go("vault") })
            RowItem(FbIcons.Shield, Tint.GREEN, "ব্যাকআপ মিলিয়ে দেখুন", "কপি ঠিকঠাক আছে কি না", onClick = { go("proof") })
            RowItem(FbIcons.Trash, Tint.GREY, "রিসাইকেল বিন", "মোছা ফাইল ৩০ দিন থাকে", last = true, onClick = { go("bin") })
        }
        SectionHead("ফোন")
        RowsCard {
            RowItem(FbIcons.Pie, Tint.GREEN, "জায়গা খালি", if (free > 0) "${gb(free)} খালি করা যায়" else "কোনটা কত জায়গা নিচ্ছে", onClick = { go("storage") })
            RowItem(FbIcons.Bolt, Tint.AMBER, "ফোন পরিষ্কার", "ডুপ্লিকেট, বড় ফাইল, পুরোনো APK", onClick = { go("optimize") })
            RowItem(FbIcons.Apps, Tint.BLUE, "অ্যাপ ব্যাকআপ", "ইনস্টল করা অ্যাপের APK", last = true, onClick = { go("apps") })
        }
        SectionHead("অ্যাপ")
        RowsCard {
            RowItem(FbIcons.Phone, Tint.GREY, "অ্যাকাউন্ট ও ডিভাইস", vm.logins?.let { "${nf(it.size)}টা ডিভাইস" } ?: "Telegram অ্যাকাউন্ট", onClick = { go("devices") })
            RowItem(FbIcons.Tune, Tint.GREY, "সেটিংস", "থিম, মোবাইল ডেটা, অ্যাপ লক", last = true, onClick = { go("settings") })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Muted("ভার্সন " + BanglaFormat.digits(BuildConfig.VERSION_NAME)) }
    }
}

@Composable
fun DevicesScreen(onBack: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    OnResume { vm.load() }
    var out by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf<Login?>(null) }
    FbScreen("অ্যাকাউন্ট ও ডিভাইস", onBack, "আপনার Telegram") {
        vm.said?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.said = null } }
        FbCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(BrandRed), contentAlignment = Alignment.Center) { T(vm.me?.full?.take(1) ?: "", 22, Bold, Color.White) }
                Column(Modifier.weight(1f)) { T(vm.me?.full ?: "আসছে", 18, Bold, lines = 1); Muted(vm.me?.phone ?: "") }
            }
        }
        FbCard(gap = 10) {
            Title("কত দিন না ঢুকলে অ্যাকাউন্ট মুছবে?")
            Muted("এটা Telegram-এর নিয়ম। অ্যাকাউন্ট মুছলে ব্যাকআপও যাবে, তাই ২৪ মাস রাখুন।")
            val l = listOf(6, 12, 18, 24)
            Segments(l.map { "${nf(it)} মাস" }, vm.ttl?.let { l.indexOf(ttlChoice(it)) } ?: -1) { vm.keepFor(l[it]) }
        }
        SectionHead("ডিভাইস")
        val logins = vm.logins
        if (logins == null) BusyBar()
        else RowsCard {
            logins.forEachIndexed { i, x ->
                RowItem(FbIcons.Phone, if (x.here) Tint.GREEN else Tint.GREY, x.device, if (x.here) "এই ফোন, এখন চালু" else "শেষবার " + BanglaFormat.ago(x.lastActive), last = i == logins.lastIndex) {
                    if (!x.here) Btn("বের করুন", Kind.ROSE, Modifier, small = true) { end = x }
                }
            }
        }
        if (vm.gate.required) RowsCard { RowItem(FbIcons.Key, Tint.GREEN, "লাইসেন্স", vm.email ?: "", last = true) { Pill("চালু আছে", Tone.SAFE) } }
        Btn("লগআউট", Kind.WHITE, icon = FbIcons.Out, small = true) { out = true }
    }
    end?.let { x -> Ask("\"${x.device}\" থেকে বের করবেন?", "ওই ফোনে FileBox-এর ব্যাকআপ বন্ধ হয়ে যাবে। Telegram-এ যা উঠেছে সব থাকবে।", "বের করুন", onNo = { end = null }) { vm.end(x); end = null } }
    if (out) Ask("লগআউট করবেন?", "এই ফোনে ব্যাকআপ থেমে যাবে। Telegram-এ যা উঠেছে সব থাকবে, আবার ঢুকলেই ফিরে পাবেন।", "লগআউট", onNo = { out = false }) { out = false; vm.logOut() }
}
