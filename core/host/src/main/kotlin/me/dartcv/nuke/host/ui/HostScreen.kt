package me.dartcv.nuke.host.ui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** The [Screen] of [application], whose Activities it follows from the moment it is made. */
class HostScreen(private val application: Application) : Screen, Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<(Activity, Boolean) -> Unit>()

    @Volatile
    private var front: WeakReference<Activity>? = null

    init {
        application.registerActivityLifecycleCallbacks(this)
    }

    override val activity: Activity? get() = front?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

    override fun toast(text: String) {
        main.post { Toast.makeText(application, text, if (text.length > SHORT) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() }
    }

    override fun post(delayMs: Long, action: () -> Unit): () -> Unit {
        val task = Runnable(action)
        main.postDelayed(task, delayMs)
        return { main.removeCallbacks(task) }
    }

    override fun listen(change: (Activity, Boolean) -> Unit): () -> Unit {
        listeners += change
        return { listeners -= change }
    }

    override fun onActivityResumed(activity: Activity) {
        front = WeakReference(activity)
        listeners.forEach { it(activity, true) }
    }

    override fun onActivityPaused(activity: Activity) {
        if (front?.get() === activity) front = null
        listeners.forEach { it(activity, false) }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private companion object {
        /** Longer texts stay on the screen longer. */
        const val SHORT = 16
    }
}
