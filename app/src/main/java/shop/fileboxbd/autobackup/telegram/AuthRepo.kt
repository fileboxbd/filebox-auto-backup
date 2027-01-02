package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.flow.StateFlow
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepo @Inject constructor(private val td: TdClient) {
    val state: StateFlow<TdApi.AuthorizationState?> get() = td.auth
    val setupError: StateFlow<String?> get() = td.setupError

    fun start() {
        td.start()
    }

    fun startOver() = td.startOver()

    suspend fun sendPhone(phone: String) {
        td.send(TdApi.SetAuthenticationPhoneNumber(phone, null))
    }

    suspend fun sendCode(code: String) {
        td.send(TdApi.CheckAuthenticationCode(code))
    }

    suspend fun resendCode() {
        td.send(TdApi.ResendAuthenticationCode(null))
    }

    suspend fun sendPassword(password: String) {
        td.send(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun sendEmail(email: String) {
        td.send(TdApi.SetAuthenticationEmailAddress(email))
    }

    suspend fun sendEmailCode(code: String) {
        td.send(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code)))
    }

    /** "Scan the QR with Telegram on another phone". The link arrives in WaitOtherDeviceConfirmation. */
    suspend fun requestQr() {
        td.send(TdApi.RequestQrCodeAuthentication(LongArray(0)))
    }

    suspend fun hasTwoStepPassword(): Boolean = td.send(TdApi.GetPasswordState()).hasPassword

    suspend fun logOut() {
        td.send(TdApi.LogOut())
    }
}
