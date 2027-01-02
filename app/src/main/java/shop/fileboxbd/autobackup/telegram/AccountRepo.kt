package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.BuildConfig
import javax.inject.Inject
import javax.inject.Singleton

data class Me(val first: String, val full: String, val phone: String)
data class Login(val id: Long, val device: String, val system: String, val lastActive: Long, val here: Boolean)

/** Name, logins and the "delete my account if away" time of the person's own Telegram. */
@Singleton
class AccountRepo @Inject constructor(private val td: TdClient) {
    private var saved: Me? = null

    suspend fun me(): Me = saved ?: td.send(TdApi.GetMe()).let { u ->
        Me(u.firstName.trim(), (u.firstName + " " + u.lastName).trim(), if (u.phoneNumber.isEmpty()) "" else "+" + u.phoneNumber)
    }.also { saved = it }

    fun forget() { saved = null }

    suspend fun ttlDays(): Int = td.send(TdApi.GetAccountTtl()).days

    suspend fun setTtlMonths(months: Int) {
        // Telegram counts in days; 730 is the most it takes.
        td.send(TdApi.SetAccountTtl(TdApi.AccountTtl(if (months >= 24) 730 else months * 30 + months / 2)))
    }

    /** Only the phones this app is logged in on. */
    suspend fun logins(): List<Login> = td.send(TdApi.GetActiveSessions()).sessions
        .filter { it.apiId == BuildConfig.TG_API_ID }
        .map { Login(it.id, it.deviceModel, (it.platform + " " + it.systemVersion).trim(), it.lastActiveDate * 1000L, it.isCurrent) }
        .sortedByDescending { it.here }

    suspend fun end(id: Long) {
        td.send(TdApi.TerminateSession(id))
    }
}
