package shop.fileboxbd.autobackup.core.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors

/** Six-digit PIN pad. Calls [onPin] when six digits are in, then clears. [dark] is for the vault's dark page. */
@Composable
fun PinPad(title: String, sub: String?, error: String?, onPin: (String) -> Unit, dark: Boolean = false, extra: (@Composable () -> Unit)? = null) {
    val c = LocalFileBoxColors.current
    val ink = if (dark) Color.White else c.text
    val key = if (dark) Color(0xFF2A2C33) else c.card
    var pin by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T(title, 22, Bold, ink, align = TextAlign.Center)
        if (sub != null) T(sub, 15, color = if (dark) Color(0xFFC2C6CF) else c.textMuted, align = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), modifier = Modifier.padding(vertical = 8.dp).semantics { contentDescription = "${BanglaFormat.number(pin.length.toLong())}টা সংখ্যা দেওয়া হয়েছে" }) {
            repeat(6) { i -> Box(Modifier.size(16.dp).clip(CircleShape).background(if (i < pin.length) (if (dark) Color.White else BrandRed) else (if (dark) Color(0xFF5A5F6B) else c.track))) }
        }
        if (error != null) T(error, 15, Semi, if (dark) Color(0xFFFF8D9A) else c.red, align = TextAlign.Center)
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<").chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { k ->
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(26.dp)).background(if (k.isEmpty()) Color.Transparent else key)
                            .clickable(enabled = k.isNotEmpty(), role = Role.Button) {
                                if (k == "<") pin = pin.dropLast(1) else if (pin.length < 6) {
                                    pin += k
                                    if (pin.length == 6) {
                                        val p = pin
                                        pin = ""
                                        onPin(p)
                                    }
                                }
                            }.semantics { if (k.isNotEmpty()) contentDescription = if (k == "<") "মুছুন" else k },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (k == "<") Icon(FbIcons.Erase, null, tint = ink, modifier = Modifier.size(26.dp))
                        else if (k.isNotEmpty()) T(BanglaFormat.number(k.toLong()), 27, Semi, ink)
                    }
                }
            }
        }
        extra?.invoke()
    }
}

fun biometricAvailable(ctx: android.content.Context): Boolean =
    BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

/** The phone's own fingerprint or face prompt. */
fun askBiometric(activity: FragmentActivity, title: String, onOk: () -> Unit) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText("PIN দিন")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build(),
    )
}

@Composable
fun BiometricButton(title: String, onOk: () -> Unit) {
    val ctx = LocalContext.current
    val act = ctx.findActivity() as? FragmentActivity ?: return
    if (!biometricAvailable(ctx)) return
    Btn("আঙুলের ছাপ দিয়ে খুলুন", Kind.SOFT, Modifier, icon = FbIcons.Finger, small = true) { askBiometric(act, title, onOk) }
}
