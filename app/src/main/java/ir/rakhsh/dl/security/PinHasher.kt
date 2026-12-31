package ir.rakhsh.dl.security

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PINs are never stored, only a PBKDF2 digest with a random salt. The iteration count is a
 * compromise: high enough to make guessing from a stolen preferences file slow, low enough
 * that a phone from 2016 unlocks in well under a second.
 */
object PinHasher {

    private const val ITERATIONS = 60_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    fun newSalt(): String = ByteArray(SALT_BYTES)
        .also { SecureRandom().nextBytes(it) }
        .toHex()

    fun hash(pin: String, saltHex: String): String =
        derive(pin, saltHex.fromHex()).toHex()

    fun verify(pin: String, saltHex: String, expectedHash: String): Boolean {
        val salt = runCatching { saltHex.fromHex() }.getOrNull() ?: return false
        return derive(pin, salt).toHex() == expectedHash
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { String.format(java.util.Locale.US, "%02x", it) }

    private fun String.fromHex(): ByteArray {
        require(length % 2 == 0) { "Odd hex length" }
        return ByteArray(length / 2) { index ->
            substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}

/** What happened when a PIN was checked, so the UI can say the right thing. */
sealed interface PinCheck {
    data object Correct : PinCheck
    data class Wrong(val attemptsLeft: Int) : PinCheck
    data class CoolDown(val secondsLeft: Long) : PinCheck
}
