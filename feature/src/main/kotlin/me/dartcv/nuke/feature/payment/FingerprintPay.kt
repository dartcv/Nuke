package me.dartcv.nuke.feature.payment

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.app.AlertDialog
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputFilter
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.security.GeneralSecurityException
import java.util.Collections
import java.util.WeakHashMap
import javax.crypto.Cipher

/**
 * Types the payment password into WeChat's own field once the user's fingerprint has unlocked it. The password is in no option, record
 * or log; [PasswordVault] has it. Everything that goes wrong leaves the field to the user.
 */
@TargetApi(Build.VERSION_CODES.P)
@Feature(id = "payment.fingerprint", category = Category.PAYMENT, hotToggle = true)
@Requires(queries = [PaymentQueries.PasswordField::class, PaymentQueries.PasswordKey::class], capabilities = [GetAccount::class])
object FingerprintPay : FeatureEntry {
    val setPassword = actionOption()
    val forgetPassword = actionOption()

    private const val LENGTH = 6
    private const val LOOK_EVERY_MS = 300L

    /** WeChat prepares the field before it shows it, and sometimes never does. */
    private const val LOOKS = 100
    private val NEW_PASSWORD_PAGES = setOf("WalletSetPasswordUI", "WalletPwdConfirmUI")

    override fun FeatureScope.install() {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) { "Android can ask for a fingerprint since version 9" }
        val vault = PasswordVault(File(folder, "password"), BiometricKey)
        val open = Open().also { onClose { it.close?.invoke() } }
        val asked = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        after(PaymentQueries.PasswordField) {
            val field = args[0] as? View ?: return@after
            if (!queries.method(PaymentQueries.PasswordKey).declaringClass.isInstance(field)) return@after
            post { if (asked.add(field)) whenShown(field, LOOKS) { if (!isForNewPassword()) askFor(field, vault, open) } }
        }
        onTap(setPassword) { enterPassword(vault, open) }
        onTap(forgetPassword) {
            background {
                vault.forget()
                ui.toast(R.string.payment_fingerprint_forgotten)
            }
        }
    }

    /** Whether the page in front sets a new payment password, where the old one would be wrong. */
    private fun FeatureScope.isForNewPassword(): Boolean = ui.activity?.javaClass?.simpleName in NEW_PASSWORD_PAGES

    /** The dialog that is open, of which there is one at most. Main thread. */
    private class Open {
        var close: (() -> Unit)? = null
    }

    private fun FeatureScope.whenShown(field: View, looks: Int, action: () -> Unit) {
        if (field.isShown) action() else if (looks > 0) post(LOOK_EVERY_MS) { whenShown(field, looks - 1, action) }
    }

    private fun FeatureScope.askFor(field: View, vault: PasswordVault, open: Open) = background {
        val account = accountNow() ?: return@background
        val cipher = try {
            vault.toOpen(account)
        } catch (_: GeneralSecurityException) {
            ui.toast(R.string.payment_fingerprint_outdated)
            null
        } ?: return@background
        unlock(cipher, R.string.payment_fingerprint_pay, open) { unlocked ->
            if (unlocked == null) return@unlock
            val password = vault.open(account, unlocked)
            post {
                type(password, field)
                password.fill(0)
            }
        }
    }

    /** As the keys of WeChat's keyboard do. Not when the user has left the payment in the meantime. */
    private fun FeatureScope.type(password: ByteArray, field: View) {
        if (!field.isShown) return
        val press = queries.method(PaymentQueries.PasswordKey)
        // What the user has typed so far.
        repeat(LENGTH) { Members.invoke(press, field, KeyEvent.KEYCODE_DEL) }
        for (digit in password) Members.invoke(press, field, KeyEvent.KEYCODE_0 + (digit - '0'.code.toByte()))
    }

    /** Shows Android's own dialog over the Activity in front. [action] runs in the background once, without the cipher unless the user succeeded. */
    @SuppressLint("MissingPermission") // WeChat, in whose process this runs, has it.
    private fun FeatureScope.unlock(cipher: Cipher, title: Int, open: Open, action: (Cipher?) -> Unit) = post {
        val activity = ui.activity
        if (activity == null || open.close != null) return@post background { action(null) }
        val cancel = CancellationSignal()
        open.close = cancel::cancel
        fun end(unlocked: Cipher?) {
            open.close = null
            background { action(unlocked) }
        }
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(Strings.get(title))
            .setNegativeButton(Strings.get(R.string.web_cancel), activity.mainExecutor) { _, _ -> end(null) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        prompt.build().authenticate(BiometricPrompt.CryptoObject(cipher), cancel, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = end(result.cryptoObject?.cipher)

            override fun onAuthenticationError(code: Int, text: CharSequence?) {
                end(null)
                val canceled = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                if (!canceled) text?.let { ui.toast(it.toString()) }
            }
        })
    }

    /** A plain dialog of Android's, not one of the module's page, so that the password passes through nothing but this class. */
    private fun FeatureScope.enterPassword(vault: PasswordVault, open: Open) {
        val activity = ui.activity?.takeIf { open.close == null } ?: return
        val fields = List(2) { passwordField(activity, if (it == 0) R.string.payment_fingerprint_enter else R.string.payment_fingerprint_repeat) }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val space = activity.dp(20f).toInt()
            setPadding(space, space / 2, space, 0)
            fields.forEach(::addView)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(Strings.get(R.string.option_payment_fingerprint_set_password_title))
            .setMessage(Strings.get(R.string.payment_fingerprint_warning))
            .setView(box)
            .setNegativeButton(Strings.get(R.string.web_cancel), null)
            .setPositiveButton(Strings.get(R.string.web_confirm)) { _, _ ->
                val (password, repeated) = fields.map(::digitsOf)
                post {
                    val same = password.size == LENGTH && password.contentEquals(repeated)
                    if (same) keep(password, vault, open) else ui.toast(R.string.payment_fingerprint_mismatch)
                    repeated.fill(0)
                }
            }
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        open.close = dialog::dismiss
        dialog.setOnDismissListener { open.close = null }
        dialog.show()
    }

    private fun FeatureScope.keep(password: ByteArray, vault: PasswordVault, open: Open) = background {
        val account = accountNow() ?: return@background
        val cipher = try {
            vault.toSave()
        } catch (_: GeneralSecurityException) {
            // Android makes no such key before there is a fingerprint.
            return@background ui.toast(R.string.payment_fingerprint_none)
        }
        unlock(cipher, R.string.payment_fingerprint_keep, open) { unlocked ->
            if (unlocked != null) {
                vault.save(account, password, unlocked)
                ui.toast(R.string.payment_fingerprint_kept)
            }
            password.fill(0)
        }
    }

    private fun passwordField(activity: Activity, hint: Int) = EditText(activity).apply {
        this.hint = Strings.get(hint)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters = arrayOf(InputFilter.LengthFilter(LENGTH))
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        isSaveEnabled = false
    }

    /** Takes them out of the field. */
    private fun digitsOf(field: EditText): ByteArray {
        val text = field.text
        return ByteArray(text.length) { text[it].code.toByte() }.also { text.clear() }
    }
}
