package me.dartcv.nuke.host.lifecycle

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewTreeObserver
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.Subscription
import me.dartcv.nuke.runtime.startup.StartupPhase
import me.dartcv.nuke.runtime.startup.StartupTimeline
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Drives [timeline] from the host's Application lifecycle (docs/01 section 5):
 * ATTACH when Instrumentation.newApplication returns (Application.attach, including the host's own attachBaseContext
 * override, has fully run), CRITICAL before and EARLY after Instrumentation.callApplicationOnCreate (Application.onCreate
 * itself is an empty boot-classpath method that may be inlined), and, when [trackFirstFrame], DEFERRED after the first
 * draw of any resumed Activity.
 */
class HostLifecycle(
    private val hooks: HookService,
    private val timeline: StartupTimeline,
    private val trackFirstFrame: Boolean,
) {
    @Volatile
    var application: Application? = null
        private set

    @Volatile
    var activityResumed: Boolean = false
        private set

    private val drawn = AtomicBoolean()
    private var attachSubscription: Subscription? = null
    private var resumeSubscription: Subscription? = null

    fun install() {
        attachSubscription = hooks.after(NEW_APPLICATION) {
            val app = (outcome as? Outcome.Returned)?.value as? Application ?: return@after
            if (application != null) return@after
            application = app
            attachSubscription?.unsubscribe()
            timeline.advance(StartupPhase.ATTACH)
        }
        hooks.before(CALL_APPLICATION_ON_CREATE) {
            if (isOurs(args[0])) timeline.advance(StartupPhase.CRITICAL)
        }
        hooks.after(CALL_APPLICATION_ON_CREATE) {
            if (isOurs(args[0]) && outcome is Outcome.Returned) timeline.advance(StartupPhase.EARLY)
        }
        if (trackFirstFrame) {
            // Kept until a draw happens: the first resumed Activity may finish without ever drawing (a trampoline).
            resumeSubscription = hooks.after(CALL_ACTIVITY_ON_RESUME) {
                val activity = args[0] as? Activity ?: return@after
                activityResumed = true
                if (!drawn.get()) awaitFirstDraw(activity)
            }
        }
    }

    private fun isOurs(app: Any?): Boolean = app != null && app === application

    private fun awaitFirstDraw(activity: Activity) {
        val view = activity.window?.decorView ?: return
        val handler = Handler(Looper.getMainLooper())
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                // A draw listener cannot remove itself while the tree is drawing.
                handler.post { view.viewTreeObserver.removeOnDrawListener(this) }
                if (!drawn.compareAndSet(false, true)) return
                handler.post {
                    resumeSubscription?.unsubscribe()
                    resumeSubscription = null
                    timeline.advance(StartupPhase.DEFERRED)
                }
            }
        }
        view.viewTreeObserver.addOnDrawListener(listener)
    }

    private companion object {
        val NEW_APPLICATION = Instrumentation::class.java.getDeclaredMethod(
            "newApplication", ClassLoader::class.java, String::class.java, Context::class.java,
        )
        val CALL_APPLICATION_ON_CREATE =
            Instrumentation::class.java.getDeclaredMethod("callApplicationOnCreate", Application::class.java)
        val CALL_ACTIVITY_ON_RESUME = Instrumentation::class.java.getDeclaredMethod("callActivityOnResume", Activity::class.java)
    }
}
