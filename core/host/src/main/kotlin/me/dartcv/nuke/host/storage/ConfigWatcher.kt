package me.dartcv.nuke.host.storage

import android.os.FileObserver
import me.dartcv.nuke.runtime.log.Log
import java.io.File
import java.util.Collections

/**
 * Reloads [store] in a reader process when the main process renames a new config.json into place.
 * Android drops a FileObserver's watch when the observer is collected, so a started watcher is held in [active]; the
 * directory is created first (inotify cannot watch a missing one) and the watch is re-armed if it is deleted or moved.
 */
class ConfigWatcher(private val store: ConfigStore) {
    private val dir: File = checkNotNull(store.file.file.absoluteFile.parentFile)

    @Suppress("DEPRECATION") // The File constructor needs API 29; minSdk is 27.
    private val observer = object : FileObserver(dir.path, MOVED_TO or DELETE_SELF or MOVE_SELF) {
        override fun onEvent(event: Int, path: String?) = handle(event, path)
    }

    fun start() {
        active += this
        arm()
    }

    fun stop() {
        active -= this
        observer.stopWatching()
    }

    internal fun handle(event: Int, path: String?) {
        try {
            when {
                event and (FileObserver.DELETE_SELF or FileObserver.MOVE_SELF or IN_IGNORED) != 0 -> {
                    observer.stopWatching()
                    arm()
                }
                event and FileObserver.MOVED_TO != 0 && path == store.file.file.name -> store.reloadIfNewer()
            }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.w("config watcher event failed", t)
        }
    }

    private fun arm() {
        dir.mkdirs()
        observer.startWatching()
    }

    internal companion object {
        /** inotify's IN_IGNORED: the watch is gone (its directory was deleted). */
        private const val IN_IGNORED = 0x8000
        val active: MutableSet<ConfigWatcher> = Collections.synchronizedSet(mutableSetOf())
    }
}
