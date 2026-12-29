package shop.fileboxbd.autobackup.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import shop.fileboxbd.autobackup.core.crypto.VaultCrypto
import shop.fileboxbd.autobackup.restore.safeTarget
import java.io.ByteArrayOutputStream
import java.io.File

class VaultCryptoTest {
    @Test fun recoveryRoundTrip() {
        repeat(50) {
            val k = VaultCrypto.newKey()
            val code = VaultCrypto.recoveryCode(k)
            assertEquals(11, code.split('-').size)
            assertArrayEquals(k, VaultCrypto.parseRecovery(code))
            assertArrayEquals(k, VaultCrypto.parseRecovery(code.lowercase().replace("-", " ")))
        }
    }

    @Test fun typoIsCaught() {
        val k = VaultCrypto.newKey()
        val code = VaultCrypto.recoveryCode(k).toCharArray()
        code[3] = if (code[3] == 'A') 'B' else 'A'
        assertNull(VaultCrypto.parseRecovery(String(code)))
    }

    @Test fun encryptDecrypt() {
        val k = VaultCrypto.newKey()
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        VaultCrypto.encrypt(k, plain.inputStream(), out)
        assertArrayEquals(plain, VaultCrypto.decrypt(k, out.toByteArray()))
    }

    @Test(expected = Exception::class) fun wrongKeyFails() {
        val enc = VaultCrypto.encryptBytes(VaultCrypto.newKey(), "NID".toByteArray())
        VaultCrypto.decrypt(VaultCrypto.newKey(), enc)
    }

    @Test fun restorePathsStayInside() {
        val s = File("/tmp/fb-storage")
        assertEquals(File(s, "DCIM/Camera/a.jpg"), safeTarget("DCIM/Camera/a.jpg", s))
        assertNull(safeTarget("../etc/x", s))
        assertNull(safeTarget("DCIM/../../x", s))
        assertNull(safeTarget("/abs", s))
        assertNull(safeTarget("…long/path.jpg", s))
        assertNull(safeTarget("Android/data/com.x/a", s))
        assertNull(safeTarget("", s))
    }
}
