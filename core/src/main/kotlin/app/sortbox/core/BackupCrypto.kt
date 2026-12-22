package app.sortbox.core

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("Wrong password, or the backup is damaged")

/**
 * Password protection for backup files: AES-256-GCM with a key derived by PBKDF2-SHA256.
 * File layout: "SBXE" magic, 1 version byte, 16-byte salt, 12-byte IV, then the ciphertext
 * with its 16-byte tag. GCM means any tampering or a wrong password is detected.
 */
object BackupCrypto {
    private val MAGIC = "SBXE".toByteArray()
    private const val VERSION: Byte = 1
    private const val ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val MIN_ENCRYPTED_BYTES = 4 + 1 + SALT_BYTES + IV_BYTES + TAG_BYTES
    private val random = SecureRandom()

    fun isEncrypted(data: ByteArray): Boolean =
        data.size > MAGIC.size && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        require(password.isNotEmpty()) { "Password is empty" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC + VERSION)
        return MAGIC + VERSION + salt + iv + cipher.doFinal(plain)
    }

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        require(isEncrypted(data)) { "Not an encrypted backup" }
        require(data.size >= MIN_ENCRYPTED_BYTES) { "Encrypted backup is truncated or damaged" }
        var pos = MAGIC.size
        val version = data[pos++]
        require(version == VERSION) { "Unsupported backup version $version" }
        val salt = data.copyOfRange(pos, pos + SALT_BYTES); pos += SALT_BYTES
        val iv = data.copyOfRange(pos, pos + IV_BYTES); pos += IV_BYTES
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC + VERSION)
        return try {
            cipher.doFinal(data, pos, data.size - pos)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            SecretKeySpec(bytes, "AES")
        } finally {
            bytes.fill(0)
        }
    }
}
