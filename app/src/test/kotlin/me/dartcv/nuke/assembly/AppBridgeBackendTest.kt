package me.dartcv.nuke.assembly

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AppBridgeBackendTest {
    private var language = "system"
    private val backend = AppBridgeBackend(
        endpoints = { JSONArray() }, call = { id, _ -> JSONObject().put("id", id) },
        info = mapOf("buildId" to "b1"), language = { language }, strings = { mapOf("app_name" to "X") },
    )

    @Test fun initReadsTheCurrentLanguage() {
        language = "zh-Hant"
        val r = backend.init()
        assertEquals("zh-Hant", r.getString("language"))
        assertEquals("b1", r.getJSONObject("info").getString("buildId"))
        assertEquals("X", r.getJSONObject("strings").getString("app_name"))
    }

    @Test fun removedListenersGetNothing() {
        val seen = mutableListOf<String>()
        val remove = backend.addListener { m, _ -> seen += "a:$m" }
        backend.addListener { m, _ -> seen += "b:$m" }
        backend.emit("config.changed")
        remove()
        backend.emit("i18n.changed")
        assertEquals(listOf("a:config.changed", "b:config.changed", "b:i18n.changed"), seen)
    }
}
