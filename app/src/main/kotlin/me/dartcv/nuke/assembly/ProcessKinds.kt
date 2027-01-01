package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.loader.HostScope

/** WeChat runs mini programs and mini games in a few numbered processes, which it reuses. */
private val MINI_APP = Regex("appbrand[0-9]+")

/** Null for a process that the module does not enter. */
internal fun HostScope.kindOf(processName: String): ProcessKind? = when {
    !accepts(processName) -> null
    processName == packageName -> ProcessKind.MAIN
    MINI_APP.matches(childName(processName).orEmpty()) -> ProcessKind.MINI_APP
    else -> ProcessKind.OTHER
}
