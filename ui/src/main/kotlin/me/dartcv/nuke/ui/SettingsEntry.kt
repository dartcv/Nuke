package me.dartcv.nuke.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.PersistableBundle
import android.widget.Toast
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.ui.FilePicker
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.hook.arg
import java.io.File
import java.lang.reflect.Method

/** Opens the settings page inside the host (docs/10 section 2). It needs no query, so none can break it. */
@Feature(id = "system.settings_entry", category = Category.SYSTEM)
class SettingsEntry : FeatureEntry {
    override fun FeatureScope.install() {
        val pictures = PicturePicker(FilePicker(hooks, File(folder, "picked"), ::background))
        val launcher = SettingsLauncher(::failed) { activity, onClosed ->
            PageDialog(activity, checkNotNull(UiEnvironment.current) { "UiEnvironment is not set" }, pictures, question = null, onClosed).also { it.show() }
        }
        val welcome = WelcomeLauncher(
            needed = {
                val environment = UiEnvironment.current
                environment != null && environment.welcomePending && environment.needsWelcome()
            },
            onFailure = ::failed,
            onGone = {
                UiEnvironment.current?.let { environment ->
                    environment.welcomeShowing = false
                    environment.welcomePending = false
                    environment.onWelcomeClosed?.invoke()
                }
            },
            open = { activity, onClosed ->
                val environment = checkNotNull(UiEnvironment.current) { "UiEnvironment is not set" }
                environment.welcomeShowing = true
                PageDialog(
                    activity, environment, pictures = null, question = null, welcome = true,
                    onClosed = {
                        environment.welcomeShowing = false
                        onClosed()
                    },
                ).also { it.show() }
            },
        )
        UiEnvironment.current?.let { environment ->
            environment.open = launcher::openOn
            environment.welcomePending = environment.needsWelcome()
        }
        val group = GroupOnPage({ method, action -> after(method) { action(receiver!!, arg(0), arg(1)) } }, launcher::openOn) {
            UiEnvironment.current?.onFailure?.invoke(it)
        }
        val activity = Activity::class.java
        after(
            instrumentation("callActivityOnCreate", activity, Bundle::class.java),
            instrumentation("callActivityOnCreate", activity, Bundle::class.java, PersistableBundle::class.java),
        ) {
            // A restored Activity gets its old Intent again, extra included.
            if (args[1] == null) launcher.onIntent(arg<Activity>(0).intent)
            group.onCreated(arg(0))
        }
        for (method in newIntentMethods()) after(method) { launcher.onIntent(args[1] as? Intent) }
        after(instrumentation("callActivityOnResume", activity)) {
            launcher.onResumed(arg(0))
            if (!launcher.isShowing) welcome.onResumed(arg(0))
        }
        after(instrumentation("callActivityOnPause", activity)) { welcome.onPaused(arg(0)) }
        after(instrumentation("callActivityOnDestroy", activity)) {
            launcher.onDestroyed(arg(0))
            welcome.onDestroyed(arg(0))
        }
    }

    /**
     * The module's group in WeChat's settings. It is a convenience: when the page has another shape, only the fallback entry
     * remains. [hook] runs its action after each call of a method, with the receiver and the first two arguments; [open] takes
     * care of its own failures.
     */
    internal class GroupOnPage(
        private val hook: (Method, (Any, Any, Int) -> Unit) -> Unit, private val open: (Activity) -> Unit, private val onFailure: (Throwable) -> Unit,
    ) {
        private var hooked = false
        private var failed = false

        /** The page is there, but its list is not laid out yet. No query finds the method: this has to work before the first scan. */
        fun onCreated(activity: Activity) {
            if (hooked || !SettingsGroup.isPage(activity)) return
            hooked = true
            contained { hook(SettingsGroup.filler(activity.javaClass.classLoader!!), ::onFilled) }
        }

        private fun onFilled(search: Any, holder: Any, boxId: Int) {
            if (failed) return
            contained {
                val activity = Members.call(search, "getContext") as Activity
                SettingsGroup.add(holder, boxId, Strings.get(R.string.settings_group), Strings.get(R.string.app_name)) { open(activity) }
            }
        }

        /** What a Hook's callback throws would stop the whole entry. */
        private inline fun contained(action: () -> Unit) {
            try {
                action()
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                // Once: every visit of the page would fail the same way.
                failed = true
                onFailure(t)
            }
        }
    }

    private fun failed(activity: Activity, error: Throwable) {
        UiEnvironment.current?.onFailure?.invoke(error)
        if (Strings.isReady) Toast.makeText(activity, Strings.get(R.string.settings_open_failed), Toast.LENGTH_LONG).show()
    }

    internal companion object {
        /** The plain overload and, from Android 15 on, the one with a ComponentCaller that new Intents go through. */
        fun newIntentMethods(): List<Method> = Instrumentation::class.java.declaredMethods.filter {
            val p = it.parameterTypes
            it.name == "callActivityOnNewIntent" && p.size >= 2 && p[0] == Activity::class.java && p[1] == Intent::class.java
        }
    }

    private fun instrumentation(name: String, vararg parameters: Class<*>) =
        Instrumentation::class.java.getDeclaredMethod(name, *parameters)
}
