package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.Pending
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings

/**
 * Main thread. Takes [step] in the background for one of [all] after the other, with a pause between them. A dialog counts and
 * can stop it; nothing begins without one. [step] says why there must not be another, or null. [onEnd] hears that, and how
 * many steps were taken without a problem, on the main thread; it is not called when the feature ends before.
 */
internal fun <T> FeatureScope.oneByOne(title: String, all: List<T>, pauseMs: LongRange, step: (T) -> String?, onEnd: (done: Int, problem: String?) -> Unit) {
    var done = 0
    var isStopped = false
    var pause: Pending? = null
    fun progress() = Strings.get(R.string.contact_progress, done, all.size)
    val dialog = ui.dialog {
        DialogContent(
            title = title,
            text = progress(),
            buttons = listOf(DialogButton(Strings.get(R.string.contact_stop))),
            onCancel = {
                isStopped = true
                // Otherwise the step that is being taken ends it.
                pause?.let {
                    it.cancel()
                    onEnd(done, null)
                }
            },
        )
    } ?: return
    fun next(delayMs: Long) {
        pause = post(delayMs) {
            pause = null
            background {
                val problem = step(all[done])
                post {
                    if (problem == null) done++
                    if (problem == null && !isStopped && done < all.size) {
                        dialog.setText(progress())
                        next(pauseMs.random())
                    } else {
                        if (!isStopped) dialog.close()
                        onEnd(done, problem)
                    }
                }
            }
        }
    }
    next(0)
}
