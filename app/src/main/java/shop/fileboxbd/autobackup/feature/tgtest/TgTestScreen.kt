package shop.fileboxbd.autobackup.feature.tgtest

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.SafeLight
import shop.fileboxbd.autobackup.feature.login.Notice

@Composable
fun TgTestScreen(vm: TgTestViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val view = LocalView.current
    DisposableEffect(vm.busy) {
        view.keepScreenOn = vm.busy
        onDispose { view.keepScreenOn = false }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::upload) }
    var askLogout by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Telegram পরীক্ষা", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Text(
            "একটা ছবি আর একটা বড় ফাইল (৬০০ MB-এর মতো) তুলে আবার নামিয়ে দেখুন হুবহু মেলে কি না। কাজ চলার সময় এই পাতা খোলা রাখুন।",
            style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
        )

        Card {
            val g = vm.group
            when {
                vm.groupError != null -> Text(vm.groupError!!, color = MaterialTheme.colorScheme.error)
                g == null -> Text("ব্যাকআপের গ্রুপ খোঁজা হচ্ছে…", color = c.textMuted)
                else -> {
                    Text(
                        if (g.created) "\"FileBox Backup\" গ্রুপ তৈরি হয়েছে" else "\"FileBox Backup\" গ্রুপ পাওয়া গেছে",
                        style = MaterialTheme.typography.titleMedium, color = Safe,
                    )
                    Text("এই প্রাইভেট গ্রুপে শুধু আপনি আছেন। গ্রুপটা মুছবেন না।", style = MaterialTheme.typography.bodyMedium, color = c.text)
                    if (g.autoDeleteTurnedOff) {
                        Text("গ্রুপে অটো-ডিলিট চালু ছিল, বন্ধ করে দিয়েছি।", style = MaterialTheme.typography.bodyMedium, color = c.text)
                    }
                }
            }
        }

        if (vm.twoStepOn == false) {
            Notice(
                "Telegram-এ টু-স্টেপ পাসওয়ার্ড চালু নেই",
                "চালু করলে কেউ আপনার নম্বর দিয়ে ব্যাকআপে ঢুকতে পারবে না। Telegram অ্যাপে Settings > Privacy and Security > Two-Step Verification-এ গিয়ে চালু করুন।",
            )
        }

        Button(
            onClick = { pick.launch(arrayOf("*/*")) },
            enabled = vm.group != null && !vm.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandRed, contentColor = Color.White),
        ) { Text("একটা ফাইল বেছে তুলুন", style = MaterialTheme.typography.labelLarge) }

        vm.last?.let { l ->
            Card {
                Text(l.name, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(
                    "${BanglaFormat.size(l.size)}, ${BanglaFormat.number(l.messageIds.size.toLong())}টি অংশ" +
                        if (l.verified) ", যাচাই করা" else "",
                    style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
                )
                Button(
                    onClick = vm::downloadAndCheck,
                    enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A1A1A), contentColor = Color.White),
                ) { Text("নামিয়ে SHA-256 মেলান", style = MaterialTheme.typography.labelLarge) }
            }
        }

        vm.progress?.let { p ->
            Card {
                Text(p + (vm.percent?.let { " " + BanglaFormat.percent((it * 100).toInt()) } ?: ""), color = c.text)
                val pc = vm.percent
                if (pc != null) LinearProgressIndicator(progress = { pc }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(color = BrandRed, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = vm::cancel) { Text("থামান", color = BrandRed) }
            }
        }

        vm.result?.let { r ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (vm.resultGood) SafeLight else Color(0xFFFFE9C7)).padding(14.dp),
            ) {
                Text(r, style = MaterialTheme.typography.titleSmall, color = if (vm.resultGood) Safe else Color(0xFF7A4200))
            }
        }

        TextButton(onClick = { askLogout = true }, enabled = !vm.busy) { Text("Telegram থেকে লগআউট", color = c.textMuted) }
    }

    if (askLogout) {
        AlertDialog(
            onDismissRequest = { askLogout = false },
            title = { Text("লগআউট করবেন?") },
            text = { Text("Telegram-এ রাখা ব্যাকআপ মুছবে না। আবার লগইন করলে সব পাবেন।") },
            confirmButton = { TextButton(onClick = { askLogout = false; vm.logOut() }) { Text("লগআউট", color = BrandRed) } },
            dismissButton = { TextButton(onClick = { askLogout = false }) { Text("থাক") } },
        )
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}
