package me.dartcv.nuke.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.OpenDialog

/** Main thread. Shows [content] over [activity] as the page draws dialogs. What it calls runs in [run]; [onGone] hears once that it is gone. */
fun UiEnvironment.show(activity: Activity, content: DialogContent, run: (() -> Unit) -> Unit, onGone: () -> Unit): OpenDialog =
    ContentDialog(activity, this, Question(content, run, onGone)).apply { show() }

private class ContentDialog(private val activity: Activity, private val environment: UiEnvironment, private val question: Question) : OpenDialog {
    private val main = Handler(Looper.getMainLooper())
    private val dialog = PageDialog(activity, environment, pictures = null, question, ::closed)

    /** Until the page runs nothing is seen, but the dialog takes every touch. */
    private val giveUp = Runnable {
        if (dialog.isReady) return@Runnable
        environment.onFailure(IllegalStateException("The page of a dialog did not start"))
        question.drop()
        dialog.dismiss()
    }

    fun show() {
        dialog.show()
        main.postDelayed(giveUp, START_MS)
        // An Activity that ends takes the window away without a word to the dialog, which has threads and a WebView to give back.
        dialog.window!!.decorView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    main.post {
                        question.drop()
                        dialog.abandon()
                    }
                }
            },
        )
    }

    private fun closed() {
        main.removeCallbacks(giveUp)
        question.gone()
    }

    override fun setText(text: String) {
        question.text = text
        dialog.textChanged()
    }

    override fun setProgress(progress: Float) {
        question.progress = progress.coerceIn(0f, 1f)
        dialog.progressChanged()
    }

    override fun refresh() {
        main.post(dialog::trayChanged)
    }

    override fun close() {
        question.drop()
        // A dialog of an Activity that is gone cannot be dismissed any more.
        if (activity.isDestroyed) dialog.abandon() else dialog.dismiss()
    }

    private companion object {
        /** The first WebView of a process takes a while. */
        const val START_MS = 8_000L
    }
}
