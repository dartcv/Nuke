package me.dartcv.nuke.feature.payment

import android.annotation.TargetApi
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import me.dartcv.nuke.host.storage.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the key of a [PasswordVault] is kept. */
internal interface VaultKey {
    /** In place of the one before. */
    fun create(): SecretKey

    fun find(): SecretKey?

    fun delete()
}

/**
 * A key that never leaves the phone's secure hardware, or the system's key store where there is none. Android lets it do one thing
 * for each successful check of a strong biometric, and destroys it when a fingerprint is added or all are removed.
 */
@TargetApi(Build.VERSION_CODES.P)
internal object BiometricKey : VaultKey {
    private const val STORE = "AndroidKeyStore"
    private const val NAME = "me.dartcv.nuke.payment"

    override fun create(): SecretKey {
        delete()
        val spec = KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        // Before Android 11 only biometrics unlock a key that asks for every use; later this has to be said.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec.build()) }.generateKey()
    }

    override fun find(): SecretKey? = store().getKey(NAME, null) as SecretKey?

    override fun delete() = store().deleteEntry(NAME)

    private fun store(): KeyStore = KeyStore.getInstance(STORE).apply { load(null) }
}

/**
 * The payment password of one account, readable only with a cipher that the user's fingerprint has unlocked. The [file] has nothing
 * but what the cipher made of it. Waits for files and the key store.
 */
internal class PasswordVault(file: File, private val key: VaultKey) {
    private val file = AtomicFile(file)

    /** A cipher for [save], once it is unlocked. What was kept before is gone from here on. */
    fun toSave(): Cipher {
        forget()
        return Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key.create()) }
    }

    fun save(account: String, password: ByteArray, unlocked: Cipher) {
        unlocked.updateAAD(account.toByteArray())
        val data = unlocked.doFinal(password)
        file.update { JSONObject().put(ACCOUNT, account).put(IV, text(unlocked.iv)).put(DATA, text(data)).toString() }
    }

    /**
     * A cipher for [open], once it is unlocked; null when nothing is kept for this account. Throws after it has forgotten a password
     * that nothing can read any more, since the fingerprints have changed.
     */
    fun toOpen(account: String): Cipher? {
        val saved = read()?.takeIf { it.optString(ACCOUNT) == account } ?: return null
        return try {
            val found = key.find() ?: throw GeneralSecurityException("The key is gone")
            Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, found, GCMParameterSpec(TAG_BITS, bytes(saved.getString(IV)))) }
        } catch (e: GeneralSecurityException) {
            forget()
            throw e
        }
    }

    /** The caller overwrites what it gets. */
    fun open(account: String, unlocked: Cipher): ByteArray {
        unlocked.updateAAD(account.toByteArray())
        return unlocked.doFinal(bytes(checkNotNull(read()) { "The password was removed" }.getString(DATA)))
    }

    fun forget() {
        file.file.delete()
        key.delete()
    }

    private fun read(): JSONObject? = try {
        file.read()?.let(::JSONObject)
    } catch (_: JSONException) {
        null
    }

    private fun text(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun bytes(text: String): ByteArray = Base64.getDecoder().decode(text)

    private companion object {
        const val MODE = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val ACCOUNT = "account"
        const val IV = "iv"
        const val DATA = "data"
    }
}
