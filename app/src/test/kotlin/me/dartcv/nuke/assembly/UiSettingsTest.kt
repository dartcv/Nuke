package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.runtime.config.UiTheme
import me.dartcv.nuke.ui.bridge.BridgeError
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class UiSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val config by lazy { ConfigStore(AtomicFile(File(tmp.root, "config.json")), writable = true) }
    private var settled = 0
    private val settings by lazy { UiSettings(config, File(tmp.root, "background")) { settled++ } }

    private fun call(id: String, input: JSONObject = JSONObject()) = settings.endpoints.getValue(id).call(id, input)
    private fun set(name: String, value: Any?) = call("module.settings.set", JSONObject().put(name, value ?: JSONObject.NULL))
    private fun refused(id: String, input: JSONObject): String =
        assertThrows(BridgeError::class.java) { call(id, input) }.also { assertEquals("INVALID_ARGUMENT", it.code) }.message!!

    private val defaults = """{"language":"system","developerMode":false,"haptics":false,"theme":"system","accent":null,"recentAccents":[],
        "backgroundBlur":0,"backgroundDim":0,"cardOpacity":100,"cardBlur":false,"welcomed":false,"hasBackground":false}"""

    @Test fun defaults() = assertEquals(JSONObject(defaults).toMap(), call("module.settings.get").toMap())

    @Test fun everyValueIsKept() {
        val changes = """{"language":"en","developerMode":true,"haptics":true,"theme":"dark","accent":"#0EA5E9","recentAccents":["#010203"],
            "backgroundBlur":40,"backgroundDim":100,"cardOpacity":20,"cardBlur":true,"welcomed":true}"""
        val expected = JSONObject(changes).put("hasBackground", false).toMap()
        assertEquals(expected, call("module.settings.set", JSONObject(changes)).toMap())
        assertEquals(1, settled)
        val again = UiSettings(ConfigStore(AtomicFile(File(tmp.root, "config.json")), writable = false), File(tmp.root, "background")) {}
        assertEquals(expected, again.endpoints.getValue("module.settings.get").call("", JSONObject()).toMap())
        assertEquals(UiTheme.DARK, config.current.theme)
        assertEquals("the rest stays", 40, set("theme", "light").getInt("backgroundBlur"))
    }

    @Test fun nothingChangesWithoutAChange() {
        call("module.settings.set")
        assertEquals(0L to 0, config.current.generation to settled)
    }

    @Test fun wrongValuesAreRefusedByName() {
        val wrong = listOf(
            "language" to "fr", "developerMode" to 1, "theme" to "blue", "theme" to null, "accent" to "red", "accent" to "#12345", "accent" to 5,
            "recentAccents" to "#010203", "recentAccents" to JSONArray(listOf("#010203", 5)), "backgroundBlur" to 41, "backgroundBlur" to -1,
            "backgroundBlur" to 1.5, "backgroundBlur" to "3", "backgroundDim" to 101, "cardOpacity" to 19, "cardBlur" to "true", "welcomed" to null,
        )
        for ((name, value) in wrong) {
            val message = refused("module.settings.set", JSONObject().put(name, value ?: JSONObject.NULL))
            assertTrue("$name=$value: $message", name in message)
        }
        refused("module.settings.set", JSONObject("""{"theme":"dark","backgroundBlur":99}"""))
        assertEquals("all or nothing", 0L, config.current.generation)
    }

    @Test fun coloursHaveOneForm() {
        assertEquals("#0EA5E9", set("accent", " 0ea5e9").getString("accent"))
        assertTrue(set("accent", null).isNull("accent"))
        val many = (0 until 20).map { "#%06x".format(it / 2) }
        val kept = set("recentAccents", JSONArray(many)).getJSONArray("recentAccents")
        assertEquals((0 until 10).map { "#%06X".format(it) }, (0 until kept.length()).map(kept::get))
        assertEquals(12, set("recentAccents", JSONArray((0 until 20).map { "#%06x".format(it) })).getJSONArray("recentAccents").length())
    }

    @Test fun damagedValuesReadAsTheDefault() {
        val damaged = mapOf(
            "ui.language" to 5L, "ui.developer_mode" to "x", "ui.haptics" to null, "ui.theme" to "blue", "ui.accent" to "red", "ui.recent_accents" to 4L,
            "ui.background_blur" to 9999L, "ui.background_dim" to "a", "ui.card_opacity" to 0L, "ui.card_blur" to 1L, "ui.welcomed" to emptyList<Any>(),
        )
        config.update { it.copy(global = damaged) }
        assertEquals(JSONObject(defaults).toMap(), call("module.settings.get").toMap())
        assertEquals(UiTheme.SYSTEM, config.current.theme)
        for ((key, value) in damaged) {
            val message = assertThrows(IllegalArgumentException::class.java) { UiSettings.check(mapOf(key to value)) }.message!!
            assertTrue(message, key in message)
        }
        UiSettings.check(mapOf("ui.accent" to null, "ui.of_a_later_version" to 5L, "mcp.port" to 1L))
    }

    private val picture = "data:image/png;base64,iVBORw0KGgo="
    private fun background(value: Any?) = JSONObject().put("data", value ?: JSONObject.NULL)

    @Test fun theBackgroundComesBack() {
        assertTrue(call("module.background.get").isNull("data"))
        call("module.background.set", background(picture))
        assertEquals(picture, call("module.background.get").getString("data"))
        assertTrue(call("module.settings.get").getBoolean("hasBackground"))
        call("module.background.set", background(null))
        assertTrue(call("module.background.get").isNull("data"))
        assertFalse(call("module.settings.get").getBoolean("hasBackground"))
        call("module.background.set", background(picture))
        settings.clear()
        assertFalse(call("module.settings.get").getBoolean("hasBackground"))
    }

    @Test fun onlyPicturesAreABackground() {
        call("module.background.set", background(picture))
        val wrong = listOf(
            "", "https://example.com/a.png", "data:text/html;base64,AAAA", "data:image/svg+xml;base64,AAAA", "data:image/png;base64,",
            "data:image/png;base64,AA\"><script>", "data:image/jpeg;base64," + "A".repeat(8 shl 20), 5,
        )
        for (value in wrong) refused("module.background.set", background(value))
        refused("module.background.set", JSONObject())
        assertEquals(picture, call("module.background.get").getString("data"))
        for (id in listOf("module.background.get", "module.background.set")) assertEquals(Audience.UI_ONLY, settings.endpoints.getValue(id).audience)
    }

    /** Numbers of any width and lists by their values. Null counts as missing, since org.json for the JVM leaves it out. */
    private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().filterNot(::isNull).associateWith { key ->
        when (val value = get(key)) {
            is Number -> value.toLong()
            is JSONArray -> value.toString()
            else -> value
        }
    }
}
