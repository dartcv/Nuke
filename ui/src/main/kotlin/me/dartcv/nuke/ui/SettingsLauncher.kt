package me.dartcv.nuke.ui

import android.app.Activity
import android.content.Intent

/**
 * The fallback way into the settings (docs/10 section 2): an Intent with [EXTRA] asks for the page and the next resumed
 * Activity shows it, because the Activity that got the Intent may only forward to another one. Main thread only.
 */
class SettingsLauncher(
    private val onFailure: (activity: Activity, error: Throwable) -> Unit,
    private val open: (activity: Activity, onClosed: () -> Unit) -> AutoCloseable,
) {
    private class Shown(val activity: Activity, val dialog: AutoCloseable)

    private var wanted = false
    private var shown: Shown? = null

    /** True while the page is over the host. */
    val isShowing: Boolean get() = shown != null

    fun onIntent(intent: Intent?) {
        val asks = try {
            intent?.getBooleanExtra(EXTRA, false) == true
        } catch (_: RuntimeException) {
            false // Extras that cannot be unparcelled are the host's business.
        }
        if (!asks) return
        intent?.removeExtra(EXTRA)
        if (shown == null) wanted = true
    }

    /** Opens the page on [activity], which is visible. */
    fun openOn(activity: Activity) {
        if (shown != null) return
        wanted = true
        onResumed(activity)
    }

    fun onResumed(activity: Activity) {
        if (!wanted || shown != null || activity.isFinishing) return
        wanted = false
        var closed = false
        try {
            val dialog = open(activity) {
                closed = true
                shown = null
            }
            if (!closed) shown = Shown(activity, dialog)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onFailure(activity, t)
        }
    }

    fun onDestroyed(activity: Activity) {
        val current = shown?.takeIf { it.activity === activity } ?: return
        try {
            current.dialog.close()
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onFailure(activity, t)
        }
        shown = null
        // The user did not close it, so the next Activity shows it again.
        wanted = true
    }

    companion object {
        const val EXTRA = "me.dartcv.nuke.open_settings"
    }
}
