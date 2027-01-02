package shop.fileboxbd.autobackup.feature.login

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Tint
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.feature.start.StartHead
import shop.fileboxbd.autobackup.feature.start.StartPage

/** Telegram number, then the code (and the two-step password when there is one). */
@Composable
fun LoginScreen(of: Int, vm: LoginViewModel = hiltViewModel()) {
    val state by vm.state.collectAsState()
    val setupError by vm.setupError.collectAsState()
    val s = state
    val phoneStep = vm.changingNumber || s is TdApi.AuthorizationStateWaitPhoneNumber || s is TdApi.AuthorizationStateWaitOtherDeviceConfirmation
    StartPage(if (phoneStep || s == null) of - 2 else of - 1, of) {
        when {
            setupError == "NO_API_ID" -> Note("এই APK-তে Telegram-এর api_id বসানো হয়নি। GitHub-এর Secrets-এ TG_API_ID আর TG_API_HASH বসিয়ে আবার বিল্ড করতে হবে।")
            setupError != null && !shop.fileboxbd.autobackup.telegram.needsLogin(s) -> {
                StartHead("Telegram-এর সংযোগ খোলা যাচ্ছে না", "আগে অ্যাপটা বন্ধ করে আবার খুলে দেখুন। তাতেও না হলে নিচের বোতাম চেপে আবার ঢুকুন। Telegram-এ রাখা ব্যাকআপ যেমন আছে তেমনই থাকবে।")
                Btn("আবার ঢুকুন") { vm.startOver() }
            }
            s == null || s is TdApi.AuthorizationStateWaitTdlibParameters || s is TdApi.AuthorizationStateLoggingOut ||
                s is TdApi.AuthorizationStateClosing || s is TdApi.AuthorizationStateClosed || s is TdApi.AuthorizationStateReady ->
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BrandRed) }
            vm.changingNumber || s is TdApi.AuthorizationStateWaitPhoneNumber -> PhoneStep(vm)
            s is TdApi.AuthorizationStateWaitCode -> CodeStep(vm, s)
            s is TdApi.AuthorizationStateWaitPassword -> PasswordStep(vm, s)
            s is TdApi.AuthorizationStateWaitEmailAddress -> TextStep(vm, "একটা ইমেইল ঠিকানা দিন", "Telegram এই ঠিকানায় একটা কোড পাঠাবে।", "ইমেইল", "you@example.com", KeyboardType.Email, "পাঠান") { vm.submitEmail(it) }
            s is TdApi.AuthorizationStateWaitEmailCode -> TextStep(vm, "ইমেইলে আসা কোড দিন", "Telegram আপনার ইমেইলে একটা কোড পাঠিয়েছে।", "কোড", "123456", KeyboardType.Number, "ঢুকুন") { vm.submitEmailCode(it) }
            s is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> QrStep(vm, s.link)
            s is TdApi.AuthorizationStateWaitRegistration -> {
                StartHead("এই নম্বরে Telegram অ্যাকাউন্ট নেই", "আগে Telegram অ্যাপে এই নম্বর দিয়ে অ্যাকাউন্ট খুলুন, তারপর এখানে ঢুকুন।")
                Btn("অন্য নম্বর দিন") { vm.changingNumber = true }
            }
            else -> {
                StartHead("Telegram এখানে ঢুকতে দিচ্ছে না", "Telegram অ্যাপে একবার ঢুকে আবার চেষ্টা করুন।")
                Btn("অন্য নম্বর দিন") { vm.changingNumber = true }
            }
        }
        vm.error?.let { Note(it) }
        // Must always be on the login screen (section 6).
        T("এই অ্যাপ Telegram API ব্যবহার করে। এটি Telegram-এর অফিসিয়াল অ্যাপ নয়।", 13, color = LocalFileBoxColors.current.textMuted)
    }
}

@Composable
private fun ColumnScope.PhoneStep(vm: LoginViewModel) {
    var phone by rememberSaveable { mutableStateOf("") }
    Badge(FbIcons.Plane, Tint.BLUE, 64.dp)
    StartHead("আপনার Telegram-ই আপনার ক্লাউড", "যে নম্বরে Telegram চালান, সেটা দিন। ফাইল আপনার নিজের অ্যাকাউন্টেই থাকবে।")
    Field("Telegram নম্বর", phone, "1XXX XXXXXX", prefix = "+880", keyboard = KeyboardType.Phone) { v ->
        phone = v.filter { it.isDigit() || it == ' ' || it == '+' }.take(18)
        vm.clearError()
    }
    Btn(if (vm.busy) "পাঠানো হচ্ছে…" else "কোড পাঠান", enabled = !vm.busy && phone.count { it.isDigit() } >= 10) { vm.submitPhone(phone) }
    SmallLine(FbIcons.Shield, "নম্বর আর কোড সরাসরি Telegram-এ যায়। FileBox আপনার মেসেজ বা পাসওয়ার্ড দেখে না।")
    Btn("অন্য ফোনের Telegram দিয়ে QR স্ক্যান", Kind.WHITE, small = true, enabled = !vm.busy) { vm.changingNumber = false; vm.useQr() }
    T("নতুন ফোন হলেও আগের নম্বর দিয়েই ঢুকুন, আগের ব্যাকআপ নিজে থেকেই পাওয়া যাবে।", 14, color = LocalFileBoxColors.current.textMuted, height = 1.5)
}

@Composable
private fun ColumnScope.CodeStep(vm: LoginViewModel, s: TdApi.AuthorizationStateWaitCode) {
    var code by rememberSaveable { mutableStateOf("") }
    val inApp = s.codeInfo.type is TdApi.AuthenticationCodeTypeTelegramMessage
    Badge(FbIcons.Chat, Tint.BLUE, 64.dp)
    StartHead("কোডটা লিখুন", "+${s.codeInfo.phoneNumber.trimStart('+')} নম্বরের " + if (inApp) "Telegram অ্যাপের ভেতরে কোড গেছে।" else if (s.codeInfo.type is TdApi.AuthenticationCodeTypeSms) "SMS-এ কোড গেছে।" else "জন্য কোড গেছে।")
    if (inApp) Note("SMS-এ খুঁজবেন না। Telegram অ্যাপ খুলে \"Telegram\" নামের চ্যাটে দেখুন।")
    Field("কোড", code, "• • • • •", keyboard = KeyboardType.Number) { v -> code = v.filter { it.isDigit() }.take(8); vm.clearError() }
    Btn(if (vm.busy) "মিলিয়ে দেখা হচ্ছে…" else "ঢুকুন", enabled = !vm.busy && code.length >= 4) { vm.submitCode(code) }
    var wait by remember(s) { mutableIntStateOf(s.codeInfo.timeout.coerceIn(30, 120)) }
    LaunchedEffect(s) { while (wait > 0) { kotlinx.coroutines.delay(1000); wait-- } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinkText("নম্বর ভুল হয়েছে?") { vm.changingNumber = true }
        Spacer(Modifier.weight(1f))
        if (wait > 0) T("${BanglaFormat.number(wait.toLong())} সেকেন্ড পর আবার", 14, color = LocalFileBoxColors.current.textMuted)
        else LinkText("আবার পাঠান") { vm.resend() }
    }
}

@Composable
private fun ColumnScope.PasswordStep(vm: LoginViewModel, s: TdApi.AuthorizationStateWaitPassword) {
    var pw by rememberSaveable { mutableStateOf("") }
    Badge(FbIcons.Lock, Tint.BLUE, 64.dp)
    StartHead("টু-স্টেপ পাসওয়ার্ড দিন", "আপনার Telegram-এ এই পাসওয়ার্ড চালু আছে।" + if (s.passwordHint.isNullOrBlank()) "" else " ইঙ্গিত: ${s.passwordHint}")
    Field("পাসওয়ার্ড", pw, "", keyboard = KeyboardType.Password, hide = PasswordVisualTransformation()) { pw = it; vm.clearError() }
    Btn(if (vm.busy) "মিলিয়ে দেখা হচ্ছে…" else "ঢুকুন", enabled = !vm.busy && pw.isNotEmpty()) { vm.submitPassword(pw) }
    LinkText("অন্য নম্বর দিন") { vm.changingNumber = true }
}

@Composable
private fun ColumnScope.TextStep(vm: LoginViewModel, title: String, sub: String, label: String, hint: String, type: KeyboardType, button: String, onSubmit: (String) -> Unit) {
    var v by rememberSaveable(title) { mutableStateOf("") }
    Badge(FbIcons.Mail, Tint.BLUE, 64.dp)
    StartHead(title, sub)
    Field(label, v, hint, keyboard = type) { v = it; vm.clearError() }
    Btn(button, enabled = !vm.busy && v.isNotBlank()) { onSubmit(v) }
}

@Composable
private fun ColumnScope.QrStep(vm: LoginViewModel, link: String) {
    val bmp = remember(link) { qr(link, 720) }
    StartHead("অন্য ফোন দিয়ে QR স্ক্যান করুন", "যে ফোনে Telegram চালু আছে, সেখানে Settings > Devices > Link Desktop Device চাপুন, তারপর এই কোডটা স্ক্যান করুন।")
    Image(
        bmp.asImageBitmap(), "ঢোকার QR কোড",
        Modifier.align(Alignment.CenterHorizontally).size(250.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(12.dp),
    )
    Muted("কোডটা কিছুক্ষণ পর নিজে নিজে বদলায়।")
    LinkText("নম্বর দিয়ে ঢুকুন") { vm.changingNumber = true }
}

private fun qr(text: String, size: Int): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}
