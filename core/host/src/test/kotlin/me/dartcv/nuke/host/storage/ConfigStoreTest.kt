package me.dartcv.nuke.host.storage

import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.config.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConfigStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file by lazy { AtomicFile(File(tmp.root, "config.json")) }

    @Test fun roundTripsThroughJson() {
        val c = ModuleConfig(
            3,
            mapOf("ui.language" to "zh-Hans"),
            mapOf("chat.auto_read" to FeatureSettings(true, mapOf("mode" to "all", "limit" to 5L, "ids" to listOf("1", "2"))), "chat.other" to FeatureSettings()),
        )
        assertEquals(c, ConfigCodec.decode(ConfigCodec.encode(c)))
    }

    @Test fun updateIncrementsGenerationFromDisk() {
        val main = ConfigStore(file, writable = true)
        main.update { it.copy(global = mapOf("ui.language" to "zh-Hant")) }
        ConfigStore(file, writable = true).update { it }
        assertEquals(3, main.update { it }.generation)
    }

    @Test fun readOnlyStoreRejectsWrites() {
        assertThrows(IllegalStateException::class.java) { ConfigStore(file, writable = false).update { it } }
    }

    @Test fun readerReloadsOnlyNewerGenerations() {
        val main = ConfigStore(file, writable = true)
        val msf = ConfigStore(file, writable = false)
        var seen = 0
        msf.addListener { seen++ }
        assertFalse(msf.reloadIfNewer())
        main.update { it.copy(global = mapOf("ui.language" to "zh-Hant")) }
        assertTrue(msf.reloadIfNewer())
        assertEquals(UiLanguage.ZH_HANT, msf.current.language)
        assertEquals(1, seen)
    }

    @Test fun corruptFileIsSetAsideAndDefaultsUsed() {
        file.file.writeText("{\"version\":1,\"generation\":")
        val store = ConfigStore(file, writable = true, clock = { 42L })
        assertEquals(ModuleConfig.EMPTY, store.current)
        assertEquals("{\"version\":1,\"generation\":", File(tmp.root, "config.json.corrupt-42").readText())
    }

    @Test fun invalidImportIsRejectedWithoutWriting() {
        val store = ConfigStore(file, writable = true)
        assertThrows(ConfigFormatException::class.java) { ConfigCodec.decode("{\"version\":2,\"generation\":1}") }
        assertNull(file.read())
        assertEquals(1, store.replace(ModuleConfig.EMPTY.copy(generation = 99)).generation)
    }
}
