package shop.fileboxbd.autobackup.core.crypto

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** One 6-digit FileBox PIN, for the papers and the app lock. Only a slow hash is stored. */
@Singleton
class PinStore @Inject constructor(private val kv: KeyValueStore) {
    suspend fun isSet(): Boolean = kv.getString(K_HASH) != null

    suspend fun set(pin: String) = withContext(Dispatchers.Default) {
        require(pin.length == 6 && pin.all { it.isDigit() })
        val salt = VaultCrypto.salt()
        kv.putString(K_SALT, b64(salt))
        kv.putString(K_HASH, b64(VaultCrypto.pinHash(pin, salt)))
        kv.remove(K_FAILS)
    }

    /** Seconds to wait before the next try, 0 when a try is allowed. */
    suspend fun waitSeconds(now: Long = System.currentTimeMillis()): Long {
        val until = kv.getLong(K_UNTIL) ?: return 0
        return ((until - now) / 1000).coerceAtLeast(0)
    }

    suspend fun check(pin: String): Boolean = withContext(Dispatchers.Default) {
        if (waitSeconds() > 0) return@withContext false
        val salt = kv.getString(K_SALT)?.let { unb64(it) } ?: return@withContext false
        val hash = kv.getString(K_HASH)?.let { unb64(it) } ?: return@withContext false
        val ok = MessageDigest.isEqual(hash, VaultCrypto.pinHash(pin, salt))
        if (ok) {
            kv.remove(K_FAILS)
        } else {
            val fails = (kv.getLong(K_FAILS) ?: 0) + 1
            kv.putLong(K_FAILS, fails)
            if (fails >= 5) kv.putLong(K_UNTIL, System.currentTimeMillis() + 30_000L * (fails - 4))
        }
        ok
    }

    suspend fun biometricOn(): Boolean = kv.getLong(K_BIO) == 1L
    suspend fun setBiometric(on: Boolean) = kv.putLong(K_BIO, if (on) 1 else 0)
    suspend fun appLockOn(): Boolean = (kv.getLong(K_APP) == 1L).also { LockState.appLockEnabled = it }

    suspend fun setAppLock(on: Boolean) {
        kv.putLong(K_APP, if (on) 1 else 0)
        LockState.appLockEnabled = on
        if (on) LockState.unlockApp() // turning it on now should not lock the person out at once
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private companion object {
        const val K_HASH = "pin_hash"
        const val K_SALT = "pin_salt"
        const val K_FAILS = "pin_fails"
        const val K_UNTIL = "pin_wait_until"
        const val K_BIO = "pin_biometric"
        const val K_APP = "app_lock_on"
    }
}
