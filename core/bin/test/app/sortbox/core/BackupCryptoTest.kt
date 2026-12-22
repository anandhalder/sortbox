package app.sortbox.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    private val plain = """{"version":1,"messages":[{"body":"hello ₹"}]}""".toByteArray()

    @Test fun roundTrip() {
        val sealed = BackupCrypto.encrypt(plain, "correct horse".toCharArray())
        assertTrue(BackupCrypto.isEncrypted(sealed))
        assertFalse(String(sealed).contains("hello"))
        assertArrayEquals(plain, BackupCrypto.decrypt(sealed, "correct horse".toCharArray()))
    }

    @Test(expected = WrongPasswordException::class)
    fun wrongPasswordIsRejected() {
        BackupCrypto.decrypt(BackupCrypto.encrypt(plain, "a".toCharArray()), "b".toCharArray())
    }

    @Test(expected = WrongPasswordException::class)
    fun tamperingIsDetected() {
        val sealed = BackupCrypto.encrypt(plain, "pw".toCharArray())
        sealed[sealed.size - 20] = (sealed[sealed.size - 20].toInt() xor 1).toByte()
        BackupCrypto.decrypt(sealed, "pw".toCharArray())
    }

    @Test fun plainJsonIsNotEncrypted() {
        assertFalse(BackupCrypto.isEncrypted(plain))
    }
}
