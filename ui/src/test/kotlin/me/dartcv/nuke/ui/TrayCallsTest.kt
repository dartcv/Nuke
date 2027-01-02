package me.dartcv.nuke.ui

import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.FileNotFoundException

class TrayCallsTest {
    private val heard = ArrayList<String>()

    private val tray = object : FileTray {
        override val kind = FileTray.Kind.VOICES
        override var shown = "gone"
        private var packs = listOf(FileTray.Pack("", listOf(FileTray.Item("a.mp3", "a"))), FileTray.Pack("Cats", emptyList()))
        override fun packs() = packs
        override fun switches() = mapOf("double_tap" to true)
        override fun switch(key: String, on: Boolean) = Unit.also { heard += "$key $on" }
        override fun pictures(files: List<String>) = emptyMap<String, String>()
        override fun lengths(files: List<String>) = files.associateWith { 1200 }
        override fun send(file: String) = Unit.also { heard += "send $file" }
        override fun play(file: String): Int = throw FileNotFoundException("/data/user/0/secret name")
        override fun stop() = Unit.also { heard += "stop" }
        override fun add(pack: String) = Unit.also { heard += "add $pack" }
        override fun move(files: List<String>, pack: String) = Unit.also { heard += "move $files $pack" }
        override fun remove(files: List<String>) = Unit.also { heard += "remove $files" }
        override fun rename(file: String, name: String) = Unit.also { heard += "rename $file $name" }
        override fun addPack(name: String) = "$name (2)".also { packs = packs + FileTray.Pack(it, emptyList()) }
        override fun renamePack(pack: String, name: String) = "Cats"
        override fun removePack(pack: String) = Unit.also { heard += "remove pack $pack" }
    }
    private val calls = TrayCalls(tray)

    private fun call(action: String, params: String = "{}") = calls.call(action, JSONObject(params))

    @Test fun theStateHasThePacksAndTheSwitches() {
        val state = call("read") as JSONObject
        val packs = state.getJSONArray("packs")
        assertEquals(listOf("", "Cats"), List(packs.length()) { packs.getJSONObject(it).getString("id") })
        val file = packs.getJSONObject(0).getJSONArray("files").getJSONObject(0)
        assertEquals("a.mp3" to "a", file.getString("id") to file.getString("name"))
        assertEquals("a pack that is no longer there", "", state.getString("shown"))
        assertEquals(true, state.getJSONObject("switches").getBoolean("double_tap"))
    }

    @Test fun whatChangesTheFilesAnswersWithThem() {
        assertEquals("Dogs (2)", (call("add_pack", """{"name":"Dogs"}""") as JSONObject).getString("shown"))
        assertEquals("Cats", (call("rename_pack", """{"pack":"Birds","name":"Cats"}""") as JSONObject).getString("shown"))
        assertEquals("", (call("remove_pack", """{"pack":"Cats"}""") as JSONObject).getString("shown"))
        for (action in listOf("move", "remove")) assertEquals(3, (call(action, """{"files":["a.mp3"],"pack":"Cats"}""") as JSONObject).getJSONArray("packs").length())
        call("rename", """{"file":"a.mp3","name":"b"}""")
        assertEquals(listOf("remove pack Cats", "move [a.mp3] Cats", "remove [a.mp3]", "rename a.mp3 b"), heard)
    }

    @Test fun theRestReachesTheFeature() {
        call("send", """{"file":"a.mp3"}""")
        call("switch", """{"key":"double_tap","on":false}""")
        call("add", """{"pack":"Cats"}""")
        call("stop")
        call("show", """{"pack":"Cats"}""")
        assertEquals(listOf("send a.mp3", "double_tap false", "add Cats", "stop"), heard)
        assertEquals("Cats", tray.shown)
        assertEquals(1200, (call("lengths", """{"files":["a.mp3"]}""") as JSONObject).getInt("a.mp3"))
    }

    @Test fun aFailureDoesNotTellNames() {
        val error = assertThrows(BridgeError::class.java) { call("play", """{"file":"secret name"}""") }
        assertFalse(error.message!!.contains("secret"))
        for (bad in listOf("send" to "{}", "move" to """{"files":[1],"pack":""}""", "switch" to """{"key":"a"}""", "nothing" to "{}")) {
            assertEquals("INVALID_ARGUMENT", assertThrows(BridgeError::class.java) { call(bad.first, bad.second) }.code)
        }
    }

    @Test fun theDialogSaysWhichFiles() {
        val question = Question(DialogContent("Voices", tray = tray, buttons = emptyList()), { it() }, {})
        assertEquals("VOICES", question.toJson().getString("tray"))
    }
}
