package me.dartcv.nuke.feature.common

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** The server did not say 200. [answer] is the start of what it said, for the user's eyes: it may repeat what was sent, so it is no part of the message. */
internal class HttpFailure(val status: Int, val answer: String) : IOException("HTTP $status")

/**
 * The text at [url], in UTF-8; with a [body], which is JSON, what the server answers to that. Waits for the network; follows no redirects, so that
 * [headers] with a key go nowhere else, and keeps no cookies.
 */
@Throws(IOException::class)
internal fun fetchText(url: String, maxBytes: Int, timeoutMs: Int, headers: Map<String, String> = emptyMap(), body: String? = null): String {
    val answer = ByteArrayOutputStream()
    fetch(url, answer, maxBytes.toLong(), timeoutMs, headers, body?.toByteArray(), redirects = false)
    return answer.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

/** Puts what is at [url] into [target]. Waits for the network. */
@Throws(IOException::class)
internal fun download(url: String, target: File, maxBytes: Long, timeoutMs: Int = 15_000) {
    target.outputStream().use { fetch(url, it, maxBytes, timeoutMs, mapOf("User-Agent" to "Mozilla/5.0"), body = null, redirects = true) }
    if (target.length() == 0L) throw IOException("The file is empty")
}

private const val MAX_FAILURE_BYTES = 4096

private fun fetch(url: String, out: OutputStream, maxBytes: Long, timeoutMs: Int, headers: Map<String, String>, body: ByteArray?, redirects: Boolean) {
    val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("This is no web address")
    try {
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.instanceFollowRedirects = redirects
        connection.useCaches = false
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.doOutput = true
            // With a fixed length the body is never sent a second time after a lost connection.
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        if (status != HttpURLConnection.HTTP_OK) throw HttpFailure(status, connection.errorStream?.use(::startOf).orEmpty())
        connection.inputStream.use { input ->
            val buffer = ByteArray(16 * 1024)
            var size = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                if (size > maxBytes) throw IOException("The answer is too long")
                out.write(buffer, 0, count)
            }
        }
    } finally {
        connection.disconnect()
    }
}

private fun startOf(answer: InputStream): String {
    val start = ByteArray(MAX_FAILURE_BYTES)
    var size = 0
    while (size < start.size) size += answer.read(start, size, start.size - size).takeIf { it > 0 } ?: break
    return start.decodeToString(0, size)
}
