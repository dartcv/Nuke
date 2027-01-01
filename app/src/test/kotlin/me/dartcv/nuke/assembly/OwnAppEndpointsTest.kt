package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnAppEndpointsTest {
    private var installed = true
    private var picker = true
    private var icon = true
    private var opened = 0
    private val app = OwnAppEndpoints(
        { mapOf("state" to "ACTIVE") }, { icon }, { icon = it }, { installed.also { if (it) opened++ } }, { picker },
        mapOf("module.settings.get" to Endpoint(false, Audience.ADMIN, "", "{}") { mapOf("theme" to "dark") }),
    )

    private fun call(id: String, vararg input: Pair<String, Any>) = app.call(id, JSONObject(input.toMap()))

    private fun problem(id: String, vararg input: Pair<String, Any>) = assertThrows(BridgeError::class.java) { call(id, *input) }.code

    @Test fun opensTheHost() {
        call("app.open_host")
        assertEquals(1, opened)
        installed = false
        assertEquals("NOT_FOUND", problem("app.open_host"))
    }

    @Test fun exportsTheApk() {
        assertEquals(0, call("app.export_apk").length())
        picker = false
        assertEquals("NOT_FOUND", problem("app.export_apk"))
    }

    @Test fun theIconCanBeHiddenAndComesBack() {
        assertTrue(call("app.status.get").getBoolean("iconShown"))
        call("app.icon.set", "shown" to false)
        val status = call("app.status.get")
        assertFalse(status.getBoolean("iconShown"))
        assertEquals("ACTIVE", status.getString("state"))
        call("app.icon.set", "shown" to true)
        assertTrue(icon)
        assertEquals("INVALID_ARGUMENT", problem("app.icon.set"))
    }

    @Test fun nothingOfTheHostIsReachable() {
        assertEquals("dark", call("module.settings.get").getString("theme"))
        assertEquals("NOT_FOUND", problem("module.features.list"))
        assertEquals("WRITE", app.endpoints.toJson().getJSONObject(1).getString("effect"))
        assertEquals("app.icon.set", app.endpoints.toJson().getJSONObject(1).getString("id"))
    }

    @Test fun onlyTheProjectsOwnPagesCanBeOpened() {
        val opened = mutableListOf<String>()
        val (id, link) = linkEndpoint { opened.add(it) }
        link.call(id, JSONObject().put("link", "source"))
        assertEquals(listOf("https://github.com/dartcv/Nuke"), opened)
        assertEquals("INVALID_ARGUMENT", assertThrows(BridgeError::class.java) { link.call(id, JSONObject().put("link", "https://example.com")) }.code)
        assertEquals(1, opened.size)
        val nowhere = linkEndpoint { false }.second
        assertEquals("NOT_FOUND", assertThrows(BridgeError::class.java) { nowhere.call(id, JSONObject().put("link", "channel")) }.code)
    }
}
