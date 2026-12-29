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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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

/** Six-digit PIN pad. Calls [onPin] when six digits are in, then clears. */
@Composable
fun PinPad(title: String, sub: String?, error: String?, onPin: (String) -> Unit, extra: (@Composable () -> Unit)? = null) {
    val c = LocalFileBoxColors.current
    var pin by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.text)
        if (sub != null) Muted(sub)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.semantics { contentDescription = "${BanglaFormat.number(pin.length.toLong())}টি সংখ্যা দেওয়া হয়েছে" }) {
            repeat(6) { i ->
                Box(Modifier.size(16.dp).clip(CircleShape).background(if (i < pin.length) BrandRed else c.textMuted.copy(alpha = 0.3f)))
            }
        }
        if (error != null) Text(error, color = BrandRed, style = MaterialTheme.typography.bodyMedium)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { k ->
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(36.dp)).background(if (k.isEmpty()) c.background else c.card)
                            .clickable(enabled = k.isNotEmpty()) {
                                if (k == "⌫") pin = pin.dropLast(1) else if (pin.length < 6) {
                                    pin += k
                                    if (pin.length == 6) {
                                        val p = pin
                                        pin = ""
                                        onPin(p)
                                    }
                                }
                            }
                            .semantics { contentDescription = if (k == "⌫") "মুছুন" else k },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (k == "⌫" || k.isEmpty()) k else BanglaFormat.number(k.toLong()),
                            style = MaterialTheme.typography.headlineSmall, color = c.text,
                        )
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
    QuietButton("আঙুলের ছাপ দিয়ে খুলুন") { askBiometric(act, title, onOk) }
}
