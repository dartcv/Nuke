package me.dartcv.nuke.mcp

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class McpServerTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val store = McpStore({ null }, {}, System::currentTimeMillis)
    private val made = store.create(TokenSpec("a", callsPerMinute = 30))
    private var work: () -> Unit = {}
    private val tool = McpTool("t", null, "T.", JSONObject(), null, true, false) { work(); ToolResult(JSONObject(), false) }
    private val server = McpServer(store, McpProtocol(listOf(ToolProvider { listOf(tool) }), "1") {}, headTimeoutMs = 700, readTimeoutMs = 700)

    @Before fun start() = server.start(loopback, 0)
    @After fun stop() = server.stop()

    private fun send(text: String, port: Int = server.port): String = Socket(loopback, port).use { s ->
        s.soTimeout = 10_000
        s.getOutputStream().apply { write(text.toByteArray()); flush() }
        s.getInputStream().readBytes().toString(Charsets.UTF_8)
    }
    private fun status(answer: String) = answer.substringAfter(' ').substringBefore(' ').toInt()

    private val ping = """{"jsonrpc":"2.0","id":1,"method":"ping"}"""
    private val auth = "Authorization: Bearer ${made.secret}\r\n"
    private fun post(body: String = ping, headers: String = auth, path: String = "/mcp", length: String = "Content-Length: ${body.toByteArray().size}\r\n") =
        "POST $path HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Type: application/json; charset=utf-8\r\nMCP-Protocol-Version: 2025-11-25\r\n$headers$length\r\n$body"

    @Test fun answersARequest() {
        val answer = send(post())
        assertEquals(200, status(answer))
        assertTrue(answer, answer.contains("Content-Type: application/json\r\n") && answer.contains("Connection: close\r\n"))
        val body = answer.substringAfter("\r\n\r\n")
        assertEquals(1, JSONObject(body).getInt("id"))
        assertTrue(answer.contains("Content-Length: ${body.toByteArray().size}\r\n"))
        val note = send(post("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(202 to "", status(note) to note.substringAfter("\r\n\r\n"))
    }

    @Test fun onlyTokensGetIn() {
        for (headers in listOf("", "Authorization: Bearer nope\r\n", "Authorization: Basic ${made.secret}\r\n", "X: ${made.secret}\r\n")) {
            val answer = send(post(headers = headers))
            assertEquals(401, status(answer))
            assertTrue(answer.contains("WWW-Authenticate: Bearer"))
        }
        assertEquals("the scheme has no case", 200, status(send(post(headers = "authorization: bearer ${made.secret}\r\n"))))
        store.revoke(made.token.id)
        assertEquals(401, status(send(post())))
    }

    @Test fun webPagesStayOut() {
        for (origin in listOf("https://evil.example", "null", "http://127.0.0.1")) assertEquals(403, status(send(post(headers = "${auth}Origin: $origin\r\n"))))
    }

    @Test fun otherMethodsAndPaths() {
        for (method in listOf("GET", "DELETE", "PUT", "OPTIONS")) {
            val answer = send("$method /mcp HTTP/1.1\r\nHost: x\r\n$auth\r\n")
            assertEquals(405, status(answer))
            assertTrue(answer.contains("Allow: POST"))
        }
        assertEquals(404, status(send(post(path = "/"))))
    }

    @Test fun malformedRequests() {
        for (text in listOf("\r\n\r\n", "POST /mcp\r\n\r\n", "POST  /mcp HTTP/1.1\r\n\r\n", "POST /mcp HTTP/2\r\n\r\n", "POST /mcp HTTP/1.1\r\nno colon\r\n\r\n", "POST /mcp HTTP/1.1\r\nA: 1\r\n folded\r\n\r\n", "POST /mcp HTTP/1.1\r\nBad Name: 1\r\n\r\n")) {
            assertEquals(text, 400, status(send(text)))
        }
        assertEquals("smuggling", 400, status(send(post(length = "Content-Length: 40\r\nContent-Length: 41\r\n"))))
        assertEquals(400, status(send(post(headers = auth + auth))))
        for (n in listOf("-1", "+40", "x", "")) assertEquals(n, 400, status(send(post(length = "Content-Length: $n\r\n"))))
        assertEquals(411, status(send(post(length = ""))))
        assertEquals(501, status(send(post(length = "Transfer-Encoding: chunked\r\n"))))
        assertEquals(415, status(send(post().replace("application/json; charset=utf-8", "text/plain"))))
        assertEquals("not UTF-8", 400, Socket(loopback, server.port).use { s ->
            s.getOutputStream().apply { write(post("", length = "Content-Length: 2\r\n").toByteArray()); write(byteArrayOf(0xC3.toByte(), 0x28)); flush() }
            status(s.getInputStream().readBytes().decodeToString())
        })
    }

    @Test fun sizesHaveLimits() {
        assertEquals(431, status(send(post(headers = auth + "X: ${"a".repeat(17_000)}\r\n"))))
        assertEquals(431, status(send(post(headers = auth + (1..101).joinToString("") { "X$it: 1\r\n" }))))
        assertEquals("refused before it is sent", 413, status(send(post("", length = "Content-Length: 8388609\r\n"))))
        assertEquals(413, status(send(post("", length = "Content-Length: 99999999999999999999\r\n"))))
    }

    @Test fun largeRequestsShareTheirRoom() {
        // Time enough for megabytes on a busy machine.
        val server = McpServer(store, McpProtocol(listOf(ToolProvider { listOf(tool) }), "1") {}, readTimeoutMs = 3_000).also { it.start(loopback, 0) }
        fun ask(text: String) = status(send(text, server.port))
        val busy = CountDownLatch(1)
        val go = CountDownLatch(1)
        work = {
            busy.countDown()
            go.await(20, TimeUnit.SECONDS)
        }
        fun call(pad: Int) = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"t","arguments":{"x":"${"a".repeat(pad)}"}}}"""
        var first = 0
        val large = Thread { first = ask(post(call(5_000_000))) }.apply { start() }
        try {
            assertTrue(busy.await(5, TimeUnit.SECONDS))
            assertEquals("two of them could fill WeChat's memory", 503, ask(post("", length = "Content-Length: 5000000\r\n")))
            assertEquals("small ones go on", 200, ask(post()))
        } finally {
            go.countDown()
            large.join()
        }
        assertEquals(200, first)
        assertEquals("the room is free again", 200, ask(post(call(5_000_000))))
        server.stop()
    }

    @Test fun withoutMemoryItIsBusy() {
        work = { throw OutOfMemoryError() }
        assertEquals(503, status(send(post("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"t"}}"""))))
        assertEquals(200, status(send(post())))
    }

    @Test fun curlWaitsForPermission() = Socket(loopback, server.port).use { s ->
        s.soTimeout = 5_000
        s.getOutputStream().apply { write(post("", auth + "Expect: 100-continue\r\n", length = "Content-Length: ${ping.length}\r\n").toByteArray()); flush() }
        val go = ByteArray(25)
        assertEquals(25, s.getInputStream().readNBytes(go, 0, 25))
        assertEquals("HTTP/1.1 100 Continue\r\n\r\n", String(go))
        s.getOutputStream().apply { write(ping.toByteArray()); flush() }
        assertEquals(200, status(s.getInputStream().readBytes().decodeToString()))
    }

    @Test fun slowClientsAreCutOff() = Socket(loopback, server.port).use { s ->
        val start = System.nanoTime()
        s.soTimeout = 5_000
        val answer = StringBuilder()
        try {
            for (c in post()) {
                s.getOutputStream().write(c.code)
                Thread.sleep(20)
            }
        } catch (_: IOException) {
        }
        try {
            answer.append(s.getInputStream().readBytes().decodeToString())
        } catch (_: IOException) {
        }
        assertTrue("each byte came in time, but not all of them", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 4_500)
        assertFalse(answer.contains(" 200 "))
        assertEquals("others are served", 200, status(send(post())))
    }

    @Test fun tooManyConnectionsAreTurnedAway() {
        val release = CountDownLatch(1)
        work = { release.await(10, TimeUnit.SECONDS) }
        val call = post("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"t"}}""")
        val sockets = (1..40).map { Socket(loopback, server.port).apply { soTimeout = 8_000; getOutputStream().write(call.toByteArray()) } }
        try {
            Thread.sleep(300)
            release.countDown()
            val answers = sockets.map { s -> try { s.getInputStream().readBytes().decodeToString() } catch (_: IOException) { "" } }
            assertTrue(answers.count { " 200 " in it } >= 4)
            assertTrue("the rest does not pile up", answers.count { " 200 " in it } <= 25)
        } finally {
            release.countDown()
            sockets.forEach { it.close() }
        }
    }

    /** A server with real time limits, so that nothing here is saved by a short one. */
    private fun patient(writeTimeoutMs: Int = 10_000, answer: Int = 1) = McpServer(
        store, McpProtocol(listOf(ToolProvider { listOf(McpTool("t", null, "T.", JSONObject(), null, true, false) { ToolResult(JSONObject().put("x", "a".repeat(answer)), false) }) }), "1") {},
        writeTimeoutMs = writeTimeoutMs,
    ).also { it.start(loopback, 0) }
    private fun ask(port: Int) = Socket(loopback, port).use { s ->
        s.soTimeout = 1_500
        s.getOutputStream().write(post().toByteArray())
        status(s.getInputStream().readBytes().decodeToString())
    }

    @Test fun silentConnectionsShutNobodyOut() {
        val server = patient()
        val idle = ArrayList<Socket>()
        try {
            repeat(3) {
                repeat(24) { idle += Socket(loopback, server.port) }
                assertEquals(200, ask(server.port))
            }
        } finally {
            idle.forEach { it.close() }
            server.stop()
        }
    }

    @Test fun answersNobodyReadsAreGivenUp() {
        val server = patient(writeTimeoutMs = 500, answer = 900_000)
        val call = post("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"t"}}""").toByteArray()
        val deaf = (1..16).map { Socket().apply { receiveBufferSize = 4096; connect(java.net.InetSocketAddress(loopback, server.port)); getOutputStream().write(call) } }
        try {
            Thread.sleep(2_000)
            assertEquals(200, ask(server.port))
            Thread.sleep(300) // ask's own connection
            assertEquals("no connection is left behind", 0, server.connections)
        } finally {
            deaf.forEach { it.close() }
            server.stop()
        }
    }

    @Test fun onlyWantedAddressesAreServed() {
        val server = McpServer(store, McpProtocol(emptyList(), "1") {})
        server.start(loopback, 0) { false }
        try {
            Socket(loopback, server.port).use { assertEquals(-1, it.getInputStream().read()) }
        } finally {
            server.stop()
        }
    }

    @Test fun tokensHaveARate() {
        val codes = (1..31).map { status(send(post())) }
        assertEquals(List(30) { 200 } + 429, codes)
        assertEquals("each on its own", 200, status(send(post(headers = "Authorization: Bearer ${store.create(TokenSpec("b")).secret}\r\n"))))
    }

    @Test fun stopFreesThePort() {
        val port = server.port
        val idle = Socket(loopback, port).apply { soTimeout = 10_000 }
        // One that waits to be accepted does not always hear of the end, on WSL for example.
        while (server.connections == 0) Thread.sleep(5)
        server.stop()
        assertEquals(-1, try { idle.getInputStream().read() } catch (_: java.net.SocketException) { -1 })
        assertThrows(IOException::class.java) { Socket(loopback, port) }
        server.start(loopback, port)
        assertEquals(200, status(send(post())))
        server.stop()
        server.stop()
    }

    /** The system takes connections for as long as a thread is in accept(), also when the socket was closed. */
    @Test fun nothingAcceptsOnceItStopped() {
        repeat(50) {
            server.stop()
            assertFalse("round $it", Thread.getAllStackTraces().keys.any { t -> t.name == "nuke-mcp-accept" })
            server.start(loopback, 0)
        }
    }

    @Test fun aTakenPortIsReported() {
        server.stop()
        ServerSocket(0, 1, loopback).use { taken -> assertThrows(IOException::class.java) { server.start(loopback, taken.localPort) } }
        server.start(loopback, 0)
        assertEquals(200, status(send(post())))
    }
}

private fun McpStore.create(spec: TokenSpec) = create(spec, "5")
