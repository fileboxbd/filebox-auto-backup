package shop.fileboxbd.autobackup.core.crypto

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Papers are locked on the phone before they go up (section 9): AES-256-GCM with a random
 * 256-bit key. The PIN only opens this phone; a new phone needs the recovery key.
 */
object VaultCrypto {
    private val MAGIC = byteArrayOf('F'.code.toByte(), 'B'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    private const val IV = 12
    private val rnd = SecureRandom()
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 32 letters, no 0/O/1/I

    fun newKey(): ByteArray = ByteArray(32).also { rnd.nextBytes(it) }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

    fun encrypt(key: ByteArray, input: InputStream, out: OutputStream) {
        val iv = ByteArray(IV).also { rnd.nextBytes(it) }
        out.write(MAGIC)
        out.write(iv)
        CipherOutputStream(out, cipher(Cipher.ENCRYPT_MODE, key, iv)).use { input.copyTo(it, 1 shl 16) }
    }

    fun decrypt(key: ByteArray, data: ByteArray): ByteArray {
        require(data.size > MAGIC.size + IV && data.copyOfRange(0, 4).contentEquals(MAGIC)) { "not a vault file" }
        val iv = data.copyOfRange(4, 4 + IV)
        return cipher(Cipher.DECRYPT_MODE, key, iv).doFinal(data, 4 + IV, data.size - 4 - IV)
    }

    fun encryptBytes(key: ByteArray, plain: ByteArray): ByteArray {
        val bo = ByteArrayOutputStream()
        encrypt(key, plain.inputStream(), bo)
        return bo.toByteArray()
    }

    /** 32-byte key plus a 2-byte check, written as 11 groups of 5 letters. */
    fun recoveryCode(key: ByteArray): String {
        val data = key + MessageDigest.getInstance("SHA-256").digest(key).copyOfRange(0, 2)
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.chunked(5).joinToString("-")
    }

    /** Reads a typed recovery key back. Returns null on any typo. */
    fun parseRecovery(text: String): ByteArray? {
        val clean = text.uppercase().filter { it in ALPHABET }
        if (clean.length != 55) return null
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            buffer = (buffer shl 5) or ALPHABET.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xff)
                bits -= 8
            }
        }
        val bytes = out.toByteArray()
        if (bytes.size < 34) return null
        val key = bytes.copyOfRange(0, 32)
        val check = MessageDigest.getInstance("SHA-256").digest(key).copyOfRange(0, 2)
        return if (check.contentEquals(bytes.copyOfRange(32, 34))) key else null
    }

    fun pinHash(pin: String, salt: ByteArray): ByteArray {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return f.generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
    }

    fun salt(): ByteArray = ByteArray(16).also { rnd.nextBytes(it) }
}
