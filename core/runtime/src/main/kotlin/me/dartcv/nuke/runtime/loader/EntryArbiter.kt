package me.dartcv.nuke.runtime.loader

import java.util.Properties

/**
 * First-come ownership of a process across entries (docs/04 section 3). The system properties belong
 * to the boot class loader, so entries loaded by different module class loaders share their monitor.
 */
class EntryArbiter(kind: LoaderKind, pid: Int, private val properties: Properties = System.getProperties()) {
    private val token = "${kind.name}@$pid"
    private var claimed = false

    fun claim(): Boolean = synchronized(properties) {
        if (!claimed && properties.getProperty(KEY) == null) {
            properties.setProperty(KEY, token)
            claimed = true
        }
        claimed
    }

    companion object {
        const val KEY = "me.dartcv.nuke.loader.owner"
    }
}
