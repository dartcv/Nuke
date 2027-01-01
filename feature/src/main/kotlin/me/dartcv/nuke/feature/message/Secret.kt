package me.dartcv.nuke.feature.message

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Texts that only those with the same passphrase can read: AES-256-GCM under a key that PBKDF2 makes of it. A message has the salt,
 * the nonce and the sealed text, so nothing but the passphrase has to be agreed on. The first use of each salt takes up to a second.
 */
internal class Secret(passphrase: String) {
    private val characters = passphrase.toCharArray()
    private val keys = ConcurrentHashMap<ByteBuffer, SecretKey>()

    /** One for all that this object seals, so that the key is made once. */
    private val ownSalt = random(SALT)

    fun seal(text: String): String {
        val nonce = random(NONCE)
        val sealed = cipher(Cipher.ENCRYPT_MODE, ownSalt, nonce).doFinal(text.toByteArray(UTF_8))
        return START + Base64.getEncoder().withoutPadding().encodeToString(ownSalt + nonce + sealed)
    }

    /** Null when it was sealed with another passphrase or has been changed since. */
    fun open(message: String): String? = try {
        val bytes = Base64.getDecoder().decode(message.trim().removePrefix(START))
        val body = bytes.copyOfRange(SALT + NONCE, bytes.size)
        cipher(Cipher.DECRYPT_MODE, bytes.copyOf(SALT), bytes.copyOfRange(SALT, SALT + NONCE)).doFinal(body).toString(UTF_8)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        // Not what this class writes.
        null
    }

    private fun cipher(mode: Int, salt: ByteArray, nonce: ByteArray): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, keys.getOrPut(ByteBuffer.wrap(salt)) { keyOf(salt) }, GCMParameterSpec(TAG_BITS, nonce))
        updateAAD(START.toByteArray(UTF_8))
    }

    private fun keyOf(salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(characters, salt, ROUNDS, KEY_BITS)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        /** What all of them start with. The number changes with the format. */
        const val START = "[nuke:1]"
        private const val SALT = 16
        private const val NONCE = 12
        private const val TAG_BITS = 128
        private const val KEY_BITS = 256

        /** What OWASP asks for with this hash. */
        private const val ROUNDS = 600_000

        fun isSealed(text: String): Boolean = text.trimStart().startsWith(START)

        private fun random(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)
    }
}
