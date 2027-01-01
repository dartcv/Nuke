package me.dartcv.nuke.host.storage

import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.log.Log
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * config.json (docs/07 section 7). Only the main process writes ([writable]); every write re-reads the latest disk copy
 * and bumps its generation. A corrupt file is renamed to "config.json.corrupt-<millis>" by the writer, never overwritten.
 */
class ConfigStore(val file: AtomicFile, private val writable: Boolean, private val clock: () -> Long = System::currentTimeMillis) {
    private val listeners = CopyOnWriteArrayList<(ModuleConfig) -> Unit>()

    @Volatile
    var current: ModuleConfig = decodeOrDefault(file.read())
        private set

    fun update(change: (ModuleConfig) -> ModuleConfig): ModuleConfig {
        check(writable) { "Only the main process writes config.json" }
        var written = ModuleConfig.EMPTY
        file.update { text ->
            val latest = decodeOrDefault(text)
            written = change(latest).copy(generation = latest.generation + 1)
            ConfigCodec.encode(written)
        }
        publish(written)
        return written
    }

    /** Replaces the whole config with an already decoded and validated one, as an import does. */
    fun replace(imported: ModuleConfig): ModuleConfig = update { imported }

    /** Back to the defaults; also deletes corrupt copies that were set aside. */
    fun clear() {
        update { ModuleConfig.EMPTY }
        file.file.parentFile?.listFiles { f -> f.name.startsWith(file.file.name + CORRUPT_SUFFIX) }?.forEach { it.delete() }
    }

    fun reloadIfNewer(): Boolean {
        val disk = try {
            ConfigCodec.decode(file.read() ?: return false)
        } catch (e: ConfigFormatException) {
            Log.w("config reload skipped: ${e.message}")
            return false
        }
        if (disk.generation <= current.generation) return false
        publish(disk)
        return true
    }

    fun addListener(listener: (ModuleConfig) -> Unit) {
        listeners += listener
    }

    private fun publish(config: ModuleConfig) {
        current = config
        listeners.forEach { listener ->
            try {
                listener(config)
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Log.w("config listener failed", t)
            }
        }
    }

    private fun decodeOrDefault(text: String?): ModuleConfig {
        if (text == null) return ModuleConfig.EMPTY
        return try {
            ConfigCodec.decode(text)
        } catch (e: ConfigFormatException) {
            if (writable) setAside()
            Log.w("config.json is unreadable, using defaults: ${e.message}")
            ModuleConfig.EMPTY
        }
    }

    private fun setAside() {
        val target = File(file.file.path + CORRUPT_SUFFIX + clock())
        if (!file.file.renameTo(target)) Log.w("cannot set aside corrupt config.json")
    }

    private companion object {
        const val CORRUPT_SUFFIX = ".corrupt-"
    }
}
