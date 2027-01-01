package me.dartcv.nuke.ui

import android.app.Activity

/**
 * Shows the first-start welcome page over the first visible host Activity while [needed] says the setting asks for it.
 * The dialog moves to the next Activity when a splash pauses, and closes for good once it was answered or failed to
 * open. Main thread only.
 */
internal class WelcomeLauncher(
    private val needed: () -> Boolean,
    private val onFailure: (Activity, Throwable) -> Unit,
    /** The dialog is gone after the user answered it, or after it could not be shown. */
    private val onGone: () -> Unit,
    private val open: (Activity, onClosed: () -> Unit) -> AutoCloseable,
) {
    private class Shown(val activity: Activity, val dialog: AutoCloseable)

    private var shown: Shown? = null
    private var failed = false

    fun onResumed(activity: Activity) {
        if (failed || activity.isFinishing) return
        if (!needed()) return detach()
        val current = shown
        if (current?.activity === activity) return
        detach()
        var dialog: AutoCloseable? = null
        var closed = false
        val created = try {
            open(activity) {
                if (closed) return@open
                closed = true
                val mine = shown
                if (mine != null && mine.dialog === dialog) {
                    shown = null
                    onGone()
                }
            }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            failed = true
            onFailure(activity, t)
            onGone()
            return
        }
        dialog = created
        if (closed) {
            closeQuietly(activity, created)
            return
        }
        shown = Shown(activity, created)
    }

    fun onPaused(activity: Activity) {
        if (shown?.activity === activity) detach()
    }

    fun onDestroyed(activity: Activity) {
        if (shown?.activity === activity) detach()
    }

    /** Closes a dialog without counting it as answered, so the next Activity shows the welcome again. */
    private fun detach() {
        val current = shown ?: return
        shown = null
        closeQuietly(current.activity, current.dialog)
    }

    private fun closeQuietly(activity: Activity, dialog: AutoCloseable) {
        try {
            dialog.close()
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onFailure(activity, t)
        }
    }
}
