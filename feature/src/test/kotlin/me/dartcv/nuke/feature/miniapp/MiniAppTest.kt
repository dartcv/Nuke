package me.dartcv.nuke.feature.miniapp

import android.webkit.ValueCallback
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MiniAppQueries
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Method

class MiniAppTest {
    private enum class State { HIDDEN, SHOW_CLICKABLE, SHOW_UNCLICKABLE }

    /** What the scripts run in. */
    private class Engine {
        val ran = ArrayList<String>()

        @Suppress("unused", "UNUSED_PARAMETER")
        fun evaluateJavascript(script: String, told: ValueCallback<String>?) = Unit.also { ran += script }
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun startConfig(config: JSONObject) = Unit.also { config.put("version", "8.0.81") }
        fun systemInfo(component: Any?): Map<String, Any?> = mapOf("version" to "8.0.81", "language" to "en")
        fun toFriend(context: Any?, page: Any?): State = State.HIDDEN
        fun copyLink(page: Any?, context: Any?): State = State.SHOW_UNCLICKABLE
        fun runScripts(service: Any?, engine: Any?, key: String) = Unit
        fun runScript(service: Any?, engine: Any?, path: String) = Unit
    }

    private fun method(name: String): Method = Host::class.java.declaredMethods.single { it.name == name }

    @Test fun miniProgramsHearOfTheChosenVersion() {
        val scope = FakeScope(
            mapOf(MiniAppQueries.StartConfig to method("startConfig"), MiniAppQueries.SystemInfo to method("systemInfo")),
        ).install(HostVersion)
        fun told(): List<Any?> {
            val config = JSONObject()
            scope.call(method("startConfig"), config) { Host().startConfig(config) }
            val info = scope.call(method("systemInfo"), null) { Host().systemInfo(null) } as Map<*, *>
            assertEquals("en", info["language"])
            return listOf(config.getString("version"), info["version"])
        }
        assertEquals(listOf("8.0.99", "8.0.99"), told())
        scope.change(HostVersion.version, " 9.1.0 ")
        assertEquals(listOf("9.1.0", "9.1.0"), told())
        for (wrong in listOf("", "9", "new", "9.1.0beta")) {
            scope.change(HostVersion.version, wrong)
            assertEquals(listOf("8.0.81", "8.0.81"), told())
        }
    }

    @Test fun everyEntryOfTheMenuWorks() {
        val states = listOf(method("toFriend"), method("copyLink"))
        val scope = FakeScope(mapOf(MiniAppQueries.EntryState to State::class.java, MiniAppQueries.EntryStates to states)).install(AllMenuItems)
        assertEquals(List(2) { State.SHOW_CLICKABLE }, states.map { scope.call(it, null, null) { State.HIDDEN } })
    }

    @Test fun theAdsAreReplacedBeforeTheScriptsRun() {
        val methods = listOf(method("runScripts"), method("runScript"))
        val scope = FakeScope(mapOf(MiniAppQueries.RunScripts to methods[0], MiniAppQueries.RunScript to methods[1])).install(SkipRewardAds)
        methods.forEach {
            val engine = Engine()
            scope.call(it, null, engine, "app-service.js") { engine.ran += "app" }
            assertEquals(listOf(SkipRewardAds.SCRIPT, "app"), engine.ran)
            scope.call(it, null, null, "app-service.js")
        }
    }
}
