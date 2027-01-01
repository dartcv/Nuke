package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** What the system does before it starts an Activity, for predictive back and the home layout. */
@QueryGroup("system_extra")
object SystemExtraQueries {
    /**
     * The system's launch of an Activity, before the Activity is attached. It returns nothing up to Android 8.1 and the
     * Activity since Android 9. A hidden method: it is found only where the framework lets the module see those.
     */
    object LaunchActivity : HostMethod("android.app.ActivityThread", "* handleLaunchActivity(...)")

    /** The copy of an ActivityInfo that the system keeps as it launches an Activity. */
    object ActivityInfoCopy : HostMethod("android.content.pm.ActivityInfo", "<init>(android.content.pm.ActivityInfo)")

    /** The copy of an ApplicationInfo that carries the extension flags. */
    object ApplicationInfoCopy : HostMethod("android.content.pm.ApplicationInfo", "<init>(android.content.pm.ApplicationInfo)")

    /** The main screen of WeChat. */
    object Launcher : HostClass("com.tencent.mm.ui.LauncherUI")

}
