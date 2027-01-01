package me.dartcv.nuke.host.storage

/**
 * When a main-process start counts as finished for the boot marker (docs/11 section 4): [BootGuard.CLEAR_DELAY_MS]
 * after the first frame, or, for a start that shows no Activity (WeChat is often started in the background and later
 * killed by the system), the same delay after Application.onCreate returns with no Activity resumed by then.
 */
class BootCompletion(
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val activityResumed: () -> Boolean,
    private val finish: () -> Unit,
) {
    fun onEarly() = schedule(BootGuard.CLEAR_DELAY_MS) { if (!activityResumed()) finish() }

    fun onDeferred() = schedule(BootGuard.CLEAR_DELAY_MS, finish)
}
