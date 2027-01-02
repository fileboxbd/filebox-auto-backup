package shop.fileboxbd.autobackup.feature.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.TdException
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(private val auth: AuthRepo) : ViewModel() {
    val state: StateFlow<TdApi.AuthorizationState?> = auth.state
    val setupError: StateFlow<String?> = auth.setupError

    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** True while the user wants to type another number from the code or password screen. */
    var changingNumber by mutableStateOf(false)

    init {
        auth.start()
    }

    fun startOver() = auth.startOver()

    fun submitPhone(local: String) = act {
        auth.sendPhone(BdPhone.toInternational(local))
        changingNumber = false
    }

    fun submitCode(code: String) = act { auth.sendCode(code.filter { it.isDigit() }) }
    fun resend() = act { auth.resendCode() }
    fun submitPassword(pw: String) = act { auth.sendPassword(pw) }
    fun submitEmail(email: String) = act { auth.sendEmail(email.trim()) }
    fun submitEmailCode(code: String) = act { auth.sendEmailCode(code.trim()) }
    fun useQr() = act { auth.requestQr() }

    fun clearError() {
        error = null
    }

    private fun act(block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            error = null
            try {
                block()
            } catch (e: TdException) {
                error = bangla(e)
            } finally {
                busy = false
            }
        }
    }

    private fun bangla(e: TdException): String = when {
        e.code == 429 -> "Telegram একটু থামতে বলেছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
        "PHONE_NUMBER_INVALID" in e.message -> "নম্বরটা ঠিক মনে হচ্ছে না। আবার দেখে লিখুন।"
        "PHONE_CODE_INVALID" in e.message -> "কোডটা মেলেনি। Telegram অ্যাপে আসা কোডটা আবার দেখুন।"
        "PHONE_CODE_EXPIRED" in e.message -> "কোডের মেয়াদ শেষ। নম্বর দিয়ে নতুন কোড নিন।"
        "PASSWORD_HASH_INVALID" in e.message -> "পাসওয়ার্ড মেলেনি।"
        "EMAIL" in e.message -> "ইমেইল বা ইমেইলের কোড মেলেনি।"
        else -> "সমস্যা হয়েছে: " + e.message
    }
}

object BdPhone {
    /** "01712 345678", "1712345678", "+8801712345678" all become "+8801712345678". */
    fun toInternational(input: String): String {
        val t = input.trim()
        if (t.startsWith("+") && !t.startsWith("+880")) return "+" + t.filter { it.isDigit() }
        var d = t.filter { it.isDigit() }
        if (d.startsWith("880")) d = d.removePrefix("880")
        d = d.trimStart('0')
        return "+880$d"
    }
}
