package me.dartcv.nuke.runtime.loader

/**
 * The host package, whose main process and child processes the module enters, except child processes whose names begin
 * with one of [excluded]. native/zygisk/src/scope.rs decides the same.
 */
class HostScope(val packageName: String, val excluded: Set<String>) {
    init {
        require(packageName.isNotBlank()) { "Host package must not be blank" }
        require(excluded.none { it.isBlank() }) { "An excluded prefix must not be blank" }
    }

    fun accepts(packageName: String, processName: String): Boolean = packageName == this.packageName && accepts(processName)

    fun accepts(processName: String): Boolean {
        if (processName == packageName) return true
        val child = childName(processName) ?: return false
        return excluded.none { child.startsWith(it) }
    }

    /** What follows the package and the colon; null when [processName] is no child process of the host. */
    fun childName(processName: String): String? =
        processName.takeIf { it.startsWith("$packageName:") }?.substring(packageName.length + 1)?.ifEmpty { null }
}
