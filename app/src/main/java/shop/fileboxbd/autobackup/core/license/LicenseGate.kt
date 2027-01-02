package shop.fileboxbd.autobackup.core.license

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import shop.fileboxbd.autobackup.BuildConfig
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class LicenseAnswer { OK, UNKNOWN_EMAIL, TOO_MANY_PHONES, BLOCKED, NO_NETWORK }

/**
 * Activation with the email the app was ordered with (see license-worker/). Off while the build has
 * no LICENSE_URL. A phone that was activated keeps working without network; only a clear "blocked" stops it.
 */
@Singleton
class LicenseGate @Inject constructor(private val kv: KeyValueStore) {
    val required: Boolean get() = BuildConfig.LICENSE_URL.isNotEmpty()

    suspend fun isAllowed(): Boolean = !required || kv.getString(KEY_EMAIL) != null

    suspend fun email(): String? = kv.getString(KEY_EMAIL)

    suspend fun activate(email: String): LicenseAnswer {
        val clean = email.trim().lowercase()
        val a = ask(clean)
        if (a == LicenseAnswer.OK) {
            kv.putString(KEY_EMAIL, clean)
            kv.putLong(KEY_CHECKED, System.currentTimeMillis())
        }
        return a
    }

    /** Once a week, quietly. */
    suspend fun recheck() {
        val e = email() ?: return
        if (!required || System.currentTimeMillis() - (kv.getLong(KEY_CHECKED) ?: 0) < 7L * 24 * 3600 * 1000) return
        when (ask(e)) {
            LicenseAnswer.OK -> kv.putLong(KEY_CHECKED, System.currentTimeMillis())
            LicenseAnswer.BLOCKED -> kv.remove(KEY_EMAIL)
            else -> Unit
        }
    }

    private suspend fun ask(email: String): LicenseAnswer = withContext(Dispatchers.IO) {
        val phone = kv.getString(KEY_PHONE) ?: UUID.randomUUID().toString().also { kv.putString(KEY_PHONE, it) }
        try {
            val c = URL(BuildConfig.LICENSE_URL).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("email", email).put("phone", phone).put("model", android.os.Build.MODEL).toString().toByteArray()) }
            val body = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: "{}"
            when (JSONObject(body).optString("status")) {
                "ok" -> LicenseAnswer.OK
                "unknown" -> LicenseAnswer.UNKNOWN_EMAIL
                "full" -> LicenseAnswer.TOO_MANY_PHONES
                "blocked" -> LicenseAnswer.BLOCKED
                else -> LicenseAnswer.NO_NETWORK
            }
        } catch (e: Exception) {
            LicenseAnswer.NO_NETWORK
        }
    }

    private companion object {
        const val KEY_EMAIL = "license_email"
        const val KEY_PHONE = "license_phone"
        const val KEY_CHECKED = "license_checked"
    }
}
