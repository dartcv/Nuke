package me.dartcv.nuke.assembly

/**
 * Tells the user once how the scan after an update went, on the first Activity that is visible once it has ended. [A] is
 * an Activity. Main thread.
 */
internal class ScanNotice<A : Any>(private val usable: (A) -> Boolean, private val show: (A, Content) -> Unit) {
    /** [restart]: some enabled features only start with the host. */
    data class Content(val ok: Int, val failed: Int, val restart: Boolean)

    private var visible: A? = null
    private var pending: Content? = null
    private var finished = false

    fun resumed(activity: A) {
        visible = activity
        showIfPossible()
    }

    fun paused(activity: A) {
        if (visible === activity) visible = null
    }

    fun finished(content: Content) {
        if (finished) return
        finished = true
        pending = content
        showIfPossible()
    }

    /** Tries to show what is pending again, after something that held it back is gone. */
    fun recheck() = showIfPossible()

    private fun showIfPossible() {
        val activity = visible?.takeIf(usable) ?: return
        val content = pending ?: return
        pending = null
        show(activity, content)
    }
}
