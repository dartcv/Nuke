package me.dartcv.nuke.host.storage

import android.os.FileObserver
import me.dartcv.nuke.runtime.config.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConfigWatcherTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, "no_backup/nuke") }
    private val file by lazy { AtomicFile(File(dir, "config.json")) }

    @Test fun startCreatesTheDirectoryAndStaysReachable() {
        val watcher = ConfigWatcher(ConfigStore(file, writable = false))
        watcher.start()
        assertTrue(dir.isDirectory)
        assertTrue(watcher in ConfigWatcher.active)
        watcher.stop()
        assertFalse(watcher in ConfigWatcher.active)
    }

    @Test fun movedConfigReloads() {
        val reader = ConfigStore(file, writable = false)
        val watcher = ConfigWatcher(reader).also { it.start() }
        ConfigStore(file, writable = true).update { it.copy(global = mapOf("ui.language" to "zh-Hant")) }
        watcher.handle(FileObserver.MOVED_TO, "config.json")
        assertEquals(UiLanguage.ZH_HANT, reader.current.language)
        watcher.stop()
    }

    @Test fun deletedDirectoryIsWatchedAgain() {
        val watcher = ConfigWatcher(ConfigStore(file, writable = false)).also { it.start() }
        dir.deleteRecursively()
        watcher.handle(FileObserver.DELETE_SELF, null)
        assertTrue(dir.isDirectory)
        watcher.stop()
    }
}
