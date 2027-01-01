package me.dartcv.nuke.host.ui

import android.app.Activity

/** What WeChat shows, and its main thread. */
interface Screen {
    /** The Activity in front; null while there is none that can show something. */
    val activity: Activity?

    /** Any thread. */
    fun toast(text: String)

    /** Any thread. Runs [action] on the main thread after [delayMs]; the result takes it back. */
    fun post(delayMs: Long, action: () -> Unit): () -> Unit

    /** [change] hears on the main thread of each Activity that comes to the front (true) or leaves it; the result ends that. */
    fun listen(change: (Activity, Boolean) -> Unit): () -> Unit
}
