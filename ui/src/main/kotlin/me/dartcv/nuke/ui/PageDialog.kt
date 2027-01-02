package me.dartcv.nuke.ui

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.view.ViewGroup

/**
 * Shows the page over a host Activity: the settings (docs/10 section 2), a dialog when there is a [question] (section
 * 11), or the first-start welcome alone. Main thread only.
 */
internal class PageDialog(
    private val activity: Activity,
    private val environment: UiEnvironment,
    private val pictures: PicturePicker?,
    private val question: Question?,
    private val onClosed: () -> Unit,
    /** Only the welcome dialog, over a transparent window. */
    private val welcome: Boolean = false,
) : Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar), AutoCloseable {
    private var page: SettingsPage? = null
    private var released = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val assets = checkNotNull(environment.resources()) { "Module resources are unavailable" }.assets
        val created = SettingsPage(
            activity, environment.backend, assets, environment.night, environment.debuggable,
            if (welcome) "welcome" else "host", window!!, pictures, environment.restart, question, ::dismiss,
        )
        page = created
        setContentView(created.view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    val isReady: Boolean get() = page?.isReady == true

    fun textChanged() {
        if (!released) page?.textChanged()
    }

    fun progressChanged() {
        if (!released) page?.progressChanged()
    }

    fun trayChanged() {
        if (!released) page?.trayChanged()
    }

    /** Shows the dialog, or releases everything and rethrows. */
    override fun show() {
        try {
            super.show()
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        page?.back() ?: dismiss()
    }

    override fun dismiss() {
        if (released) return
        try {
            super.dismiss()
        } finally {
            release()
            onClosed()
        }
    }

    /** The same without the window, which is gone already. */
    fun abandon() {
        if (released) return
        release()
        onClosed()
    }

    override fun close() = dismiss()

    private fun release() {
        released = true
        page?.close()
    }
}
