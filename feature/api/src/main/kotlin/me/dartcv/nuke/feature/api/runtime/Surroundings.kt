package me.dartcv.nuke.feature.api.runtime

import android.app.Activity
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.host.ui.Screen
import java.io.File

/** What the process gives every feature beside Hooks, queries and capabilities. */
interface Surroundings {
    val screen: Screen

    /** A folder for the feature [id]; it exists. */
    fun folder(id: String): File

    /** Main thread. Shows [content] over [activity]. What it calls runs in [run]; [onGone] hears once that it is gone. */
    fun dialog(activity: Activity, content: DialogContent, run: (() -> Unit) -> Unit, onGone: () -> Unit): OpenDialog

    /** Any thread. Sets the option [key] of the feature [id] to [value], which is as [OptionValues.toJson] gives it. */
    fun setOption(id: String, key: String, value: Any?)

    /** Main thread. Opens the module's page over [activity]. */
    fun openSettings(activity: Activity)

    /** Runs [action] on a thread that may wait. */
    fun background(action: () -> Unit)
}
