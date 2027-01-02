package shop.fileboxbd.autobackup.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import shop.fileboxbd.autobackup.telegram.DbKeyProvider
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Random 32-byte key for the TDLib database, stored only in wrapped form:
 * AES-GCM with a key that never leaves Android Keystore (section 6).
 */
class KeystoreDbKey(private val context: Context) : DbKeyProvider {
    private val prefs by lazy { context.getSharedPreferences("fb_secure", Context.MODE_PRIVATE) }

    @Synchronized
    override fun key(): ByteArray {
        val stored = prefs.getString(PREF, null)
        if (stored != null) {
            // Never make a new key here: that would lock the Telegram session out for good.
            var error: Exception? = null
            repeat(3) {
                try {
                    return unwrap(stored)
                } catch (e: Exception) {
                    error = e
                    Thread.sleep(200)
                }
            }
            throw IllegalStateException("stored key not readable", error)
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(PREF, wrap(fresh)).commit()
        return fresh
    }

    @Synchronized
    override fun reset() {
        prefs.edit().remove(PREF).commit()
    }

    private fun wrapper(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun wrap(raw: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapper())
        val out = c.iv + c.doFinal(raw)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun unwrap(s: String): ByteArray {
        val all = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrapper(), GCMParameterSpec(128, all, 0, 12))
        return c.doFinal(all, 12, all.size - 12)
    }

    private companion object {
        const val ALIAS = "fb_tdlib_db_wrap"
        const val PREF = "tdlib_db_key"
    }
}
