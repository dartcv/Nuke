package me.dartcv.nuke.assembly

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Process
import kotlin.system.exitProcess

internal object HostRestart {
    /** Starts the host again with all of its processes, so that features of every process take effect. */
    fun restart(activity: Activity) {
        val launcher = checkNotNull(activity.packageManager.getLaunchIntentForPackage(activity.packageName)?.component) { "The host has no launcher" }
        activity.startActivity(Intent.makeRestartActivityTask(launcher))
        val processes = activity.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
        for (p in processes) if (p.uid == Process.myUid() && p.pid != Process.myPid()) Process.killProcess(p.pid)
        // The system creates the new Activity in a new process once this one is gone. Exit handlers must not
        // run while the host's native threads do, so exitProcess only covers a kill that did not work.
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}
