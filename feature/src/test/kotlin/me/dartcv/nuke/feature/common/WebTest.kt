package me.dartcv.nuke.feature.common

import android.app.Activity
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebTest {
    @get:Rule val tmp = TemporaryFolder()

    private val asked = ArrayList<String>()
    private val answers = mapOf("/png" to "\u0089PNG\r\n\u001a\n123", "/text" to "<html>", "/amr" to "#!AMR\n1", "/empty" to "")
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val sent = exchange.requestBody.readBytes().decodeToString()
            asked += listOf(exchange.requestMethod, path, exchange.requestHeaders.getFirst("Authorization"), sent).filterNot { it.isNullOrEmpty() }.joinToString(" ")
            val (status, body) = when {
                path == "/moved" -> 302 to ""
                path == "/echo" -> 200 to "${exchange.requestHeaders.getFirst("Content-Type")} $sent"
                // Not 401: for a body of fixed length the JDK gives the status of that alone.
                path == "/refused" -> 403 to "wrong key " + "x".repeat(5000)
                else -> answers[path]?.let { 200 to it } ?: (404 to "")
            }
            val bytes = body.toByteArray(if (path == "/echo") Charsets.UTF_8 else Charsets.ISO_8859_1)
            exchange.responseHeaders.add("Location", "/png")
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.write(bytes)
            exchange.close()
        }
        start()
    }

    @After fun stop() = server.stop(0)

    private fun url(path: String) = "http://localhost:${server.address.port}$path"

    private fun fetch(path: String, maxBytes: Int = 9000, body: String? = null) = fetchText(url(path), maxBytes, 5_000, mapOf("Authorization" to "key"), body)

    @Test fun textIsAskedForAndSent() {
        assertEquals("<html>", fetch("/text"))
        assertEquals("application/json; charset=utf-8 {\"a\":\"你好\"}", fetch("/echo", body = "{\"a\":\"你好\"}"))
        assertEquals(listOf("GET /text key", "POST /echo key {\"a\":\"你好\"}"), asked)
        assertEquals("The answer is too long", assertThrows(IOException::class.java) { fetch("/text", maxBytes = 5) }.message)
    }

    @Test fun aRefusalSaysWhyButNotInItsMessage() {
        val failure = assertThrows(HttpFailure::class.java) { fetch("/refused", body = "{}") }
        assertEquals("HTTP 403", failure.message)
        assertTrue(failure.answer.startsWith("wrong key"))
        assertEquals(4096, failure.answer.length)
        assertEquals("the key goes to no other address", 302, assertThrows(HttpFailure::class.java) { fetch("/moved") }.status)
        assertEquals(listOf("POST /refused key {}", "GET /moved key"), asked)
    }

    private inner class Page : Activity() {
        override fun getCacheDir(): File = tmp.root
    }

    private fun save(vararg paths: String, isAudio: Boolean = false, store: (String, String, (OutputStream) -> Unit) -> String = { name, mime, write ->
        "$name $mime ${ByteArrayOutputStream().also(write).size()}"
    }): String = try {
        Page().saveFromWeb(paths.map(::url), "a", isAudio, store)
    } finally {
        assertEquals("no traces", emptyList<String>(), tmp.root.list()!!.toList())
    }

    private fun failure(vararg paths: String) = assertThrows(IOException::class.java) { save(*paths) }.message

    @Test fun theFirstAddressThatAnswersIsSaved() {
        assertEquals("a.png image/png 11", save("/gone", "/moved", "/amr"))
        assertEquals(listOf("GET /gone", "GET /moved", "GET /png"), asked)
        assertEquals("a.amr audio/amr 7", save("/amr"))
    }

    @Test fun whatCannotBeSavedIsSaid() {
        assertEquals("HTTP 404", failure("/empty", "/gone"))
        assertEquals("The file is empty", failure("/empty"))
        assertEquals("The format is unknown", failure("/text"))
        assertEquals("There is no address", failure())
        assertThrows(IllegalStateException::class.java) { save("/png", store = { _, _, _ -> error("No room") }) }
    }

    private fun type(start: String, isAudio: Boolean = false) = mediaTypeOf(start.toByteArray(Charsets.ISO_8859_1), isAudio)?.mime

    @Test fun filesAreKnownByTheirStart() {
        val known = mapOf(
            "\u0089PNG\r\n\u001a\n" to "image/png", "\u00ff\u00d8\u00ff\u00e0" to "image/jpeg", "GIF89a" to "image/gif", "RIFF1234WEBPVP8 " to "image/webp",
            "RIFF1234WAVEfmt " to "audio/wav", "#!AMR\n" to "audio/amr", "ID3\u0004" to "audio/mpeg", "\u00ff\u00fb\u0090" to "audio/mpeg", "\u00ff\u00f1\u0050" to "audio/aac",
            "1234ftypheic" to "image/heic", "1234ftypM4A " to "audio/mp4", "1234ftypisom" to "video/mp4",
        )
        for ((start, mime) in known) assertEquals(mime, type(start))
        assertEquals("audio/mp4", type("1234ftypisom", isAudio = true))
        for (other in listOf("", "<html>", "RIFF1234AVI ", "\u00ff", "wxgf", "\u0002#!SILK_V3")) assertNull(type(other))
    }

    @Test fun listsAreCopiedOnlyForAChange() {
        val list = listOf(1, 2, 3)
        assertEquals(null, list.without { it > 3 })
        assertEquals(listOf(1, 3), list.without { it == 2 })
        assertEquals(emptyList<Int>(), list.without { true })
    }
}
