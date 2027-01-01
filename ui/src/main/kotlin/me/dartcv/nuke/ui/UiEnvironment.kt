package me.dartcv.nuke.ui

import android.app.Activity
import android.content.res.Resources
import me.dartcv.nuke.ui.bridge.BridgeBackend

/** What :app hands to this module before the settings entry installs. */
class UiEnvironment(
    val backend: BridgeBackend,
    /** The module's own; null when they could not be opened. */
    val resources: () -> Resources?,
    /** Whether the user wants the page dark; null leaves it to the system. */
    val night: () -> Boolean?,
    val debuggable: Boolean,
    /** Starts WeChat again. Main thread; a failure stays inside. */
    val restart: (Activity) -> Unit,
    /** Whether the stored settings say that the first-start welcome has not been answered. */
    val needsWelcome: () -> Boolean,
    /** Records that the settings could not be opened or closed. */
    val onFailure: (Throwable) -> Unit,
) {
    /** Opens the settings page; null until the settings entry is there. Main thread. */
    @Volatile
    var open: ((Activity) -> Unit)? = null

    /** True while the first-start welcome is still owed, so host dialogs wait for it. Main thread. */
    @Volatile
    var welcomePending: Boolean = false

    /** True while the welcome page itself is on screen, so closing it, not saving the setting, lets the scan start. */
    @Volatile
    var welcomeShowing: Boolean = false

    /** Called on the main thread when the welcome page has closed, so a waiting dialog can show. */
    @Volatile
    var onWelcomeClosed: (() -> Unit)? = null

    companion object {
        @Volatile
        var current: UiEnvironment? = null
    }
}
