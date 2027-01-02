package me.dartcv.nuke.ui.bridge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeSessionTest {
    private val scripts = mutableListOf<String>()
    private val queued = mutableListOf<Runnable>()
    private var listener: ((String, JSONObject) -> Unit)? = null
    private var answer: (String, JSONObject) -> JSONObject = { id, input -> JSONObject().put("id", id).put("input", input) }
    private var closed = 0
    private var restarts = 0
    private val toasts = mutableListOf<String>()
    private val haptics = mutableListOf<Boolean>()
    private val sides = mutableListOf<Int>()
    private val answers = mutableListOf<List<Any?>>()
    private val files = mutableListOf<List<Any?>>()

    private val backend = object : BridgeBackend {
        override fun init() = JSONObject().put("language", "zh-Hant")
        override fun list(): JSONArray = JSONArray().put(JSONObject().put("id", "module.info.get"))
        override fun call(id: String, input: JSONObject) = answer(id, input)
        override fun addListener(listener: (String, JSONObject) -> Unit): () -> Unit {
            this@BridgeSessionTest.listener = listener
            return { this@BridgeSessionTest.listener = null }
        }
    }
    private val host = object : UiHost {
        override fun close() { closed++ }
        override fun haptic(toggle: Boolean) { haptics += toggle }
        override fun toast(key: String) { toasts += key }
        override fun pickPicture(side: Int) { sides += side }
        override fun pickFile(id: String, key: String, type: String, maxBytes: Int, side: Int) { files += listOf(id, key, type, maxBytes, side) }
        override fun restart() { restarts++ }
        override fun answer(button: Int?, chosen: List<Int>, typed: String, picked: List<String>) { answers += listOf(button, chosen, typed, picked) }
        override fun tray(action: String, params: JSONObject): Any = "$action ${params.opt("pack")}"
        override fun environment() = JSONObject().put("theme", "dark")
    }
    private val session = BridgeSession(backend, { it.run() }, { it.run() }, { scripts += it }, host)

    private fun reply(): JSONObject = scripts.single().let {
        assertTrue(it, it.startsWith("window.__nukeBridge.receive(") && it.endsWith(")"))
        JSONObject(it.removePrefix("window.__nukeBridge.receive(").removeSuffix(")"))
    }

    private fun request(method: String, params: String = "{}") =
        session.receive("""{"jsonrpc":"2.0","id":7,"method":"$method","params":$params}""")

    @Test fun initMergesHostEnvironment() {
        request("ui.init")
        val r = reply()
        assertEquals("2.0", r.getString("jsonrpc"))
        assertEquals(7, r.getInt("id"))
        assertEquals("zh-Hant", r.getJSONObject("result").getString("language"))
        assertEquals("dark", r.getJSONObject("result").getString("theme"))
    }

    @Test fun aFileIsChosenAsTheOptionSays() {
        request("ui.pickFile", """{"id":"a.b","key":"font","type":"*/*","maxBytes":100,"side":0}""")
        request("ui.pickFile", """{"id":"a.b","key":"font","type":"*/*"}""")
        assertEquals(listOf(listOf<Any?>("a.b", "font", "*/*", 100, 0)), files)
    }

    @Test fun theAnswerToADialogReachesTheHost() {
        request("ui.answer", """{"button":1,"chosen":[2,0],"typed":"hi","peers":["wxid_a"]}""")
        request("ui.answer", """{"button":null,"chosen":[3],"typed":"","peers":[]}""")
        assertEquals(listOf(listOf(1, listOf(2, 0), "hi", listOf("wxid_a")), listOf(null, listOf(3), "", emptyList<String>())), answers)
        for (bad in listOf("""{"button":1,"chosen":["x"],"typed":"","peers":[]}""", """{"button":1,"chosen":[],"typed":"","peers":[7]}""", """{"button":1,"chosen":[],"peers":[]}""")) {
            scripts.clear()
            request("ui.answer", bad)
            assertTrue(bad, reply().has("error"))
        }
        assertEquals(2, answers.size)
    }

    @Test fun theFilesOfATrayAreAskedFromTheHost() {
        request("ui.tray", """{"action":"add","pack":"Cats"}""")
        assertEquals("add Cats", reply().getString("result"))
        scripts.clear()
        request("ui.tray", "{}")
        assertTrue(reply().has("error"))
    }

    @Test fun capListAndCallReturnResults() {
        request("cap.call", """{"id":"module.x","input":{"a":1}}""")
        assertEquals("""{"a":1}""", reply().getJSONObject("result").getJSONObject("input").toString())
        scripts.clear()
        request("cap.call", """{"id":"module.x"}""")
        assertEquals("{}", reply().getJSONObject("result").getJSONObject("input").toString())
        scripts.clear()
        request("cap.list")
        assertEquals(1, reply().getJSONArray("result").length())
    }

    @Test fun hostMethodsReachTheHost() {
        request("ui.toast", """{"key":"copied"}""")
        assertEquals(listOf("copied"), toasts)
        assertTrue(reply().isNull("result"))
        request("ui.close")
        assertEquals(1, closed)
        assertEquals(0, restarts)
        request("ui.restart")
        assertEquals(1, restarts)
    }

    @Test fun aPictureIsAskedForInTheRightSize() {
        for (side in listOf(512, 0, 100_000)) request("ui.pickPicture", """{"side":$side}""")
        assertEquals(listOf(512, 1, 2048), sides)
        scripts.clear()
        request("ui.pickPicture")
        assertEquals(-32602, reply().getJSONObject("error").getInt("code"))
        assertEquals(3, sides.size)
    }

    @Test fun aSlowCapabilityHoldsNothingUp() {
        val session = BridgeSession(backend, { it.run() }, { queued += it }, { scripts += it }, host)
        fun call(id: String) = session.receive("""{"jsonrpc":"2.0","id":"$id","method":"cap.call","params":{"id":"$id"}}""")
        call("pet.get")
        assertEquals(0, scripts.size)
        call("module.x")
        call("app.x")
        assertEquals(2, scripts.size)
        assertFalse(scripts.any { it.contains("pet.get") })
        queued.single().run()
        assertTrue(scripts.last().contains("pet.get"))
    }

    @Test fun backendErrorCarriesItsCode() {
        answer = { _, _ -> throw BridgeError("NOT_FOUND", "gone") }
        request("cap.call", """{"id":"module.x"}""")
        val e = reply().getJSONObject("error")
        assertEquals(-32000, e.getInt("code"))
        assertEquals("gone", e.getString("message"))
        assertEquals("NOT_FOUND", e.getJSONObject("data").getString("code"))
    }

    @Test fun unexpectedErrorIsInternal() {
        answer = { _, _ -> error("bug") }
        request("cap.call", """{"id":"module.x"}""")
        assertEquals("INTERNAL", reply().getJSONObject("error").getJSONObject("data").getString("code"))
    }

    @Test fun stackOverflowIsAnError() {
        answer = { _, _ -> throw StackOverflowError() }
        request("cap.call", """{"id":"module.x"}""")
        assertEquals("INTERNAL", reply().getJSONObject("error").getJSONObject("data").getString("code"))
    }

    /** Android's parser yields such numbers, and its writer rejects them. */
    @Test fun nonFiniteIdsAreInvalid() {
        assertFalse(BridgeSession.isValidId(Double.NaN))
        assertFalse(BridgeSession.isValidId(Double.POSITIVE_INFINITY))
        assertTrue(BridgeSession.isValidId(1) && BridgeSession.isValidId("a") && BridgeSession.isValidId(null))
    }

    @Test fun invalidMessagesAreReported() {
        fun code(json: String): Int {
            scripts.clear()
            session.receive(json)
            return reply().getJSONObject("error").getInt("code")
        }
        assertEquals(-32700, code("{"))
        assertEquals(-32700, code("[]"))
        assertEquals(-32600, code("""{"id":1}"""))
        assertEquals(-32600, code("""{"jsonrpc":"2.0","id":{},"method":"ui.init"}"""))
        assertEquals(-32601, code("""{"jsonrpc":"2.0","id":1,"method":"ui.nope"}"""))
        assertEquals(-32602, code("""{"jsonrpc":"2.0","id":1,"method":"cap.call","params":{}}"""))
        assertEquals(-32602, code("""{"jsonrpc":"2.0","id":1,"method":"cap.call","params":[1]}"""))
    }

    @Test fun requestWithoutIdGetsNoReply() {
        session.receive("""{"jsonrpc":"2.0","method":"ui.toast","params":{"key":"k"}}""")
        assertEquals(listOf("k"), toasts)
        assertEquals(emptyList<String>(), scripts)
    }

    /** A stuck endpoint occupies the worker; the page must still be able to close. */
    @Test fun closeDoesNotWaitForTheWorker() {
        val stuck = BridgeSession(backend, { queued += it }, { queued += it }, { scripts += it }, host)
        stuck.receive("""{"jsonrpc":"2.0","id":1,"method":"cap.call","params":{"id":"x"}}""")
        stuck.receive("""{"jsonrpc":"2.0","id":2,"method":"ui.close","params":{}}""")
        assertEquals(1, closed)
        assertEquals(1, queued.size)
    }

    @Test fun whatWaitsForServersHoldsUpNothingElse() {
        val slow = ArrayList<() -> Unit>()
        val quick = BridgeSession(backend, Runnable::run, { slow += it::run }, { scripts += it }, host)
        for (id in listOf("module.peers.pictures", "contact.list_friends", "module.peers.list")) {
            quick.receive("""{"jsonrpc":"2.0","id":"$id","method":"cap.call","params":{"id":"$id"}}""")
        }
        assertEquals(2 to 1, slow.size to scripts.size)
        for (action in listOf("pictures", "send", "lengths")) {
            quick.receive("""{"jsonrpc":"2.0","id":"$action","method":"ui.tray","params":{"action":"$action"}}""")
        }
        assertEquals(4 to 2, slow.size to scripts.size)
    }

    @Test fun aVibrationDoesNotWaitForTheWorker() {
        val stuck = BridgeSession(backend, { queued += it }, { queued += it }, { scripts += it }, host)
        stuck.receive("""{"jsonrpc":"2.0","method":"ui.haptic","params":{"toggle":true}}""")
        stuck.receive("""{"jsonrpc":"2.0","method":"ui.haptic","params":{}}""")
        assertEquals(listOf(true, false), haptics)
        assertEquals(0, queued.size)
        assertEquals("it has no answer", emptyList<String>(), scripts)
    }

    @Test fun nothingIsSentAfterClose() {
        val late = BridgeSession(backend, { queued += it }, { queued += it }, { scripts += it }, host)
        late.receive("""{"jsonrpc":"2.0","id":1,"method":"cap.list"}""")
        late.close()
        late.close()
        queued.forEach { it.run() }
        late.notify("ui.back")
        late.receive("""{"jsonrpc":"2.0","id":1,"method":"ui.close"}""")
        assertEquals(emptyList<String>(), scripts)
        assertEquals(null, listener)
        assertEquals(0, closed)
    }

    @Test fun backendNotificationsAreForwarded() {
        listener!!("config.changed", JSONObject().put("generation", 3))
        val n = reply()
        assertEquals("config.changed", n.getString("method"))
        assertEquals(3, n.getJSONObject("params").getInt("generation"))
        assertFalse(n.has("id"))
    }

    @Test fun scriptEscapesLineSeparators() {
        session.notify("x", JSONObject().put("t", "a\u2028b\u2029c</script>"))
        val s = scripts.single()
        assertFalse(s.contains('\u2028') || s.contains('\u2029') || s.contains("</"))
        assertEquals("a\u2028b\u2029c</script>", reply().getJSONObject("params").getString("t"))
    }
}
