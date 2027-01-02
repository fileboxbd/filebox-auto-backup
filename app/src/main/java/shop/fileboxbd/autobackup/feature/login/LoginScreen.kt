package shop.fileboxbd.autobackup.feature.login

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.R
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.BrandRedDark
import shop.fileboxbd.autobackup.core.theme.Inter
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe

@Composable
fun LoginScreen(vm: LoginViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val state by vm.state.collectAsState()
    val setupError by vm.setupError.collectAsState()
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.fb_logo), "FileBox", Modifier.size(36.dp).clip(CircleShape))
            Text("Auto Backup", style = MaterialTheme.typography.titleLarge.copy(fontFamily = Inter), color = c.text)
        }
        MiniBox()
        val s = state
        when {
            setupError == "NO_API_ID" -> Notice(
                "এই APK-তে Telegram-এর api_id বসানো হয়নি",
                "GitHub-এর Secrets-এ TG_API_ID আর TG_API_HASH বসিয়ে আবার বিল্ড করতে হবে।",
            )
            setupError != null && !shop.fileboxbd.autobackup.telegram.needsLogin(s) -> {
                Notice(
                    "Telegram-এর সংযোগ খোলা যাচ্ছে না",
                    "আগে অ্যাপটা বন্ধ করে আবার খুলে দেখুন। তাতেও না হলে নিচের বোতাম চেপে আবার লগইন করুন। Telegram-এ রাখা ব্যাকআপ যেমন আছে তেমনই থাকবে।",
                )
                TextButton(onClick = { vm.startOver() }) { Text("আবার লগইন করুন", color = BrandRed) }
            }
            s == null || s is TdApi.AuthorizationStateWaitTdlibParameters ||
                s is TdApi.AuthorizationStateLoggingOut || s is TdApi.AuthorizationStateClosing ||
                s is TdApi.AuthorizationStateClosed || s is TdApi.AuthorizationStateReady -> Loading()
            vm.changingNumber || s is TdApi.AuthorizationStateWaitPhoneNumber -> PhoneStep(vm)
            s is TdApi.AuthorizationStateWaitCode -> CodeStep(vm, s)
            s is TdApi.AuthorizationStateWaitPassword -> PasswordStep(vm, s)
            s is TdApi.AuthorizationStateWaitEmailAddress -> TextStep(
                vm, "Telegram একটা ইমেইল ঠিকানা চাইছে", "এই ঠিকানায় একটা কোড যাবে।",
                "ইমেইল", KeyboardType.Email, "পাঠান",
            ) { vm.submitEmail(it) }
            s is TdApi.AuthorizationStateWaitEmailCode -> TextStep(
                vm, "ইমেইলে আসা কোড দিন", "Telegram আপনার ইমেইলে একটা কোড পাঠিয়েছে।",
                "কোড", KeyboardType.Number, "যাচাই করুন",
            ) { vm.submitEmailCode(it) }
            s is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> QrStep(vm, s.link)
            s is TdApi.AuthorizationStateWaitRegistration -> {
                Notice("এই নম্বরে Telegram অ্যাকাউন্ট নেই", "আগে Telegram অ্যাপে এই নম্বর দিয়ে অ্যাকাউন্ট খুলুন, তারপর এখানে লগইন করুন।")
                TextButton(onClick = { vm.changingNumber = true }) { Text("অন্য নম্বর দিন", color = BrandRed) }
            }
            else -> {
                Notice("Telegram এখানে লগইন করতে দিচ্ছে না", "Telegram অ্যাপে একবার লগইন করে আবার চেষ্টা করুন।")
                TextButton(onClick = { vm.changingNumber = true }) { Text("অন্য নম্বর দিন", color = BrandRed) }
            }
        }
        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.padding(top = 4.dp).size(14.dp).clip(RoundedCornerShape(4.dp)).background(Safe))
            Text(
                "নম্বর, কোড আর ফাইল আপনার ফোন থেকে সরাসরি Telegram-এ যায়। FileBox-এর কাছে আসে না।",
                style = MaterialTheme.typography.bodyMedium, color = c.text,
            )
        }
        // Must always be on the login screen (section 6).
        Text(
            "এই অ্যাপ Telegram API ব্যবহার করে। এটি Telegram-এর অফিসিয়াল অ্যাপ নয়।",
            style = MaterialTheme.typography.bodySmall, color = c.textMuted,
        )
    }
}

@Composable
private fun MiniBox() {
    val c = LocalFileBoxColors.current
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.padding(bottom = 70.dp).fillMaxWidth(0.62f).height(60.dp).clip(RoundedCornerShape(14.dp)).background(c.folders[1]))
        Box(Modifier.padding(bottom = 45.dp).fillMaxWidth(0.68f).height(60.dp).clip(RoundedCornerShape(14.dp)).background(c.folders[2]))
        Column(
            Modifier.fillMaxWidth(0.72f).height(100.dp).clip(RoundedCornerShape(10.dp, 10.dp, 20.dp, 20.dp)).background(BrandRed).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(70.dp, 12.dp).clip(RoundedCornerShape(6.dp)).background(BrandRedDark))
            Spacer(Modifier.height(14.dp))
            Box(Modifier.size(110.dp, 34.dp).clip(RoundedCornerShape(8.dp)).background(Color.White))
        }
    }
}

@Composable
private fun Title(title: String, sub: String) {
    val c = LocalFileBoxColors.current
    Text(title, style = MaterialTheme.typography.headlineMedium, color = c.text)
    Text(sub, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Normal), color = c.textMuted)
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = BrandRed, contentColor = Color.White),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PhoneStep(vm: LoginViewModel) {
    val c = LocalFileBoxColors.current
    var phone by rememberSaveable { mutableStateOf("") }
    Title("আপনার Telegram-ই হবে আপনার ফাইলের বাক্স", "যে নম্বরে Telegram আছে, সেটা দিন। কোড আসবে Telegram অ্যাপে।")
    Text("ফোন নম্বর", style = MaterialTheme.typography.titleSmall, color = c.text)
    OutlinedTextField(
        value = phone,
        onValueChange = { v -> phone = v.filter { it.isDigit() || it == ' ' }.take(14); vm.clearError() },
        prefix = { Text("+880  ", fontFamily = Inter, color = c.text) },
        placeholder = { Text("1XXX XXXXXX") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton("কোড পাঠান", vm.busy, enabled = phone.count { it.isDigit() } >= 10) { vm.submitPhone(phone) }
    Button(
        onClick = { vm.useQr() },
        enabled = !vm.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = c.folders[1], contentColor = c.text),
    ) { Text("অন্য ফোনের Telegram দিয়ে QR স্ক্যান করুন", style = MaterialTheme.typography.titleSmall) }
}

@Composable
private fun CodeStep(vm: LoginViewModel, s: TdApi.AuthorizationStateWaitCode) {
    var code by rememberSaveable { mutableStateOf("") }
    val where = when (s.codeInfo.type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> "Telegram অ্যাপে"
        is TdApi.AuthenticationCodeTypeSms -> "SMS-এ"
        else -> "আপনার ফোনে"
    }
    Title("কোড দিন", "${s.codeInfo.phoneNumber} নম্বরের কোড এসেছে $where।")
    OutlinedTextField(
        value = code, onValueChange = { code = it.take(8); vm.clearError() }, singleLine = true,
        label = { Text("কোড") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton("যাচাই করুন", vm.busy, enabled = code.length >= 4) { vm.submitCode(code) }
    TextButton(onClick = { vm.changingNumber = true }) { Text("নম্বর বদলান", color = BrandRed) }
}

@Composable
private fun PasswordStep(vm: LoginViewModel, s: TdApi.AuthorizationStateWaitPassword) {
    var pw by rememberSaveable { mutableStateOf("") }
    val hint = if (s.passwordHint.isNullOrBlank()) "" else " ইঙ্গিত: ${s.passwordHint}"
    Title("টু-স্টেপ পাসওয়ার্ড দিন", "আপনার Telegram-এ টু-স্টেপ পাসওয়ার্ড চালু আছে।$hint")
    OutlinedTextField(
        value = pw, onValueChange = { pw = it; vm.clearError() }, singleLine = true,
        label = { Text("পাসওয়ার্ড") }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton("লগইন করুন", vm.busy, enabled = pw.isNotEmpty()) { vm.submitPassword(pw) }
    TextButton(onClick = { vm.changingNumber = true }) { Text("নম্বর বদলান", color = BrandRed) }
}

@Composable
private fun TextStep(
    vm: LoginViewModel,
    title: String,
    sub: String,
    label: String,
    type: KeyboardType,
    button: String,
    onSubmit: (String) -> Unit,
) {
    var v by rememberSaveable(title) { mutableStateOf("") }
    Title(title, sub)
    OutlinedTextField(
        value = v, onValueChange = { v = it; vm.clearError() }, singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton(button, vm.busy, enabled = v.isNotBlank()) { onSubmit(v) }
}

@Composable
private fun QrStep(vm: LoginViewModel, link: String) {
    val c = LocalFileBoxColors.current
    val bmp = remember(link) { qr(link, 720) }
    Title(
        "অন্য ফোন দিয়ে QR স্ক্যান করুন",
        "যে ফোনে Telegram চালু আছে, সেখানে Settings > Devices > Link Desktop Device চাপুন, তারপর এই কোডটা স্ক্যান করুন।",
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            bmp.asImageBitmap(), "লগইনের QR কোড",
            Modifier.size(240.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp),
        )
    }
    Text("কোডটা কিছুক্ষণ পর নিজে নিজে বদলায়।", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
    TextButton(onClick = { vm.changingNumber = true }) { Text("নম্বর দিয়ে লগইন করুন", color = BrandRed) }
}

private fun qr(text: String, size: Int): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = BrandRed)
    }
}

@Composable
fun Notice(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFFFE9C7)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color(0xFF7A4200))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF1A1A1A))
    }
}
