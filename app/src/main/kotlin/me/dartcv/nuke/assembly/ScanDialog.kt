package me.dartcv.nuke.assembly

import android.app.Activity
import android.app.Application
import android.os.Bundle
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.ScanState
import me.dartcv.nuke.ui.UiEnvironment
import me.dartcv.nuke.ui.show

/** Shows the startup scan's progress and then a [ScanNotice] inside the host. A failure here must not reach the host. */
internal class ScanDialog(
    private val environment: () -> UiEnvironment,
    /** While this says yes, the notice and progress wait for the first-start welcome. */
    private val blocked: () -> Boolean = { false },
    private val onFailure: (Throwable) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private class Progress(val activity: Activity, val dialog: OpenDialog)

    private var visible: Activity? = null
    private var scan: ScanState = ScanState.Idle
    private var progress: Progress? = null
    /** The Activity on which the user put the progress dialog away; it is not put back until another one resumes. */
    private var dismissedOn: Activity? = null
    private val notice = ScanNotice<Activity>({ usable(it) && !blocked() && scan !is ScanState.Running }, ::show)

    /** Main thread. */
    fun changed(state: ScanState) = contained {
        scan = state
        if (state is ScanState.Running) showProgress() else closeProgress()
    }

    /** Main thread. */
    fun finished(content: ScanNotice.Content) = contained { notice.finished(content) }

    /** Main thread. Tries again after what held the notice or progress back is gone. */
    fun recheck() = contained {
        showProgress()
        notice.recheck()
    }

    override fun onActivityResumed(activity: Activity) = contained {
        if (dismissedOn !== activity) dismissedOn = null
        visible = activity
        notice.resumed(activity)
        showProgress()
    }

    override fun onActivityPaused(activity: Activity) = contained {
        notice.paused(activity)
        if (visible === activity) visible = null
        if (progress?.activity === activity) closeProgress()
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = contained {
        if (visible === activity) visible = null
        if (progress?.activity === activity) closeProgress()
        if (dismissedOn === activity) dismissedOn = null
    }

    private fun showProgress() {
        if (blocked()) return
        val running = scan as? ScanState.Running ?: return
        if (running.total <= 0) return
        val activity = visible?.takeIf(::usable) ?: return
        if (dismissedOn === activity) return
        val text = Strings.get(R.string.scan_analyzing, running.done, running.total)
        val fraction = (running.done.toFloat() / running.total).coerceIn(0f, 1f)
        val current = progress
        if (current != null && current.activity === activity) {
            current.dialog.setText(text)
            current.dialog.setProgress(fraction)
            return
        }
        closeProgress()
        var shown: OpenDialog? = null
        val dialog = environment().show(
            activity,
            DialogContent(Strings.get(R.string.scan_analyzing_title), text, buttons = emptyList(), progress = fraction),
            ::contained,
        ) {
            if (shown != null && progress?.dialog === shown) {
                progress = null
                dismissedOn = activity
            }
        }
        shown = dialog
        progress = Progress(activity, dialog)
    }

    private fun closeProgress() {
        val current = progress ?: return
        progress = null
        current.dialog.close()
    }

    private fun usable(activity: Activity): Boolean = !activity.isFinishing && !activity.isDestroyed

    private fun show(activity: Activity, content: ScanNotice.Content) {
        val result = if (content.failed == 0) Strings.get(R.string.scan_all_found) else Strings.get(R.string.scan_some_missing, content.failed)
        val environment = environment()
        val buttons = ArrayList<DialogButton>()
        if (content.restart) {
            buttons += DialogButton(Strings.get(R.string.scan_later))
            buttons += DialogButton(Strings.get(R.string.scan_restart), isMain = true) { environment.restart(activity) }
        } else {
            buttons += DialogButton(Strings.get(R.string.scan_ok), isMain = true)
        }
        val text = if (content.restart) result + "\n\n" + Strings.get(R.string.scan_restart_needed) else result
        environment.show(activity, DialogContent(Strings.get(R.string.scan_title), text, buttons = buttons), ::contained) {}
    }

    private fun contained(action: () -> Unit) {
        try {
            action()
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onFailure(t)
        }
    }
}
