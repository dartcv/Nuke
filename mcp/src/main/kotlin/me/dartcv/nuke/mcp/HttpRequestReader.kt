package me.dartcv.nuke.mcp

import java.io.EOFException
import java.io.InputStream
import java.net.Socket
import java.net.SocketTimeoutException

/** Ends a request with an HTTP error. */
internal class HttpError(val status: Int, message: String, val header: String? = null) : Exception(message)

/** Header names are in lower case; none occurs twice. */
internal class HttpHead(val method: String, val path: String, val headers: Map<String, String>)

/** Reads one HTTP/1.1 request; head and body each have a time limit in all, however slowly they arrive. Every size has a limit. */
internal class HttpRequestReader(private val socket: Socket, headTimeoutMs: Int, private val bodyTimeoutMs: Int) {
    private var deadline = System.nanoTime() + headTimeoutMs * 1_000_000L
    private val input: InputStream = socket.getInputStream()
    private val buffer = ByteArray(4096)
    private var start = 0
    private var end = 0

    fun head(): HttpHead {
        var budget = MAX_HEAD
        fun line(): String {
            val text = StringBuilder()
            while (true) {
                val b = read()
                if (--budget < 0) throw HttpError(431, "The request's head is too large")
                if (b == '\n'.code) break
                if (b > 0x7E || b < 0x20 && b != '\t'.code && b != '\r'.code) throw HttpError(400, "The request's head must be ASCII")
                text.append(b.toChar())
            }
            if (!text.endsWith('\r') || text.indexOf('\r') != text.length - 1) throw HttpError(400, "Lines must end with CR LF")
            return text.substring(0, text.length - 1)
        }
        val (method, path) = REQUEST_LINE.matchEntire(line())?.destructured ?: throw HttpError(400, "Malformed request line")
        val headers = HashMap<String, String>()
        while (true) {
            val line = line()
            if (line.isEmpty()) break
            if (headers.size == MAX_HEADERS) throw HttpError(431, "Too many headers")
            val (name, value) = HEADER.matchEntire(line)?.destructured ?: throw HttpError(400, "Malformed header")
            // Lists may be split over several headers; what this server looks at may not.
            val key = name.lowercase()
            if (headers.put(key, value.trim()) != null && key !in LISTS) throw HttpError(400, "The header $name occurs twice")
        }
        return HttpHead(method, path, headers)
    }

    /** The size of the body that comes next. */
    fun length(head: HttpHead): Int {
        if ("transfer-encoding" in head.headers) throw HttpError(501, "Send a Content-Length instead of a Transfer-Encoding")
        val text = head.headers["content-length"] ?: throw HttpError(411, "Content-Length is missing")
        if (text.isEmpty() || !text.all { it in '0'..'9' }) throw HttpError(400, "Malformed Content-Length")
        return text.toLongOrNull()?.takeIf { it <= MAX_BODY }?.toInt() ?: throw HttpError(413, "The body may have at most $MAX_BODY bytes")
    }

    fun body(head: HttpHead, length: Int): String {
        if (head.headers["expect"].equals("100-continue", ignoreCase = true)) {
            socket.getOutputStream().apply {
                write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
                flush()
            }
        }
        deadline = System.nanoTime() + bodyTimeoutMs * 1_000_000L
        val bytes = ByteArray(length) { read().toByte() }
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw HttpError(400, "The body must be UTF-8")
        }
    }

    private fun read(): Int {
        if (start == end) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) throw timeout()
            socket.soTimeout = left.toInt().coerceAtLeast(1)
            val count = try {
                input.read(buffer)
            } catch (_: SocketTimeoutException) {
                throw timeout()
            }
            if (count < 0) throw EOFException()
            start = 0
            end = count
        }
        return buffer[start++].toInt() and 0xFF
    }

    private fun timeout() = HttpError(408, "The request took too long")

    companion object {
        private const val MAX_HEAD = 16 * 1024
        private const val MAX_HEADERS = 100
        const val MAX_BODY = 8 * 1024 * 1024
        private val REQUEST_LINE = Regex("([A-Z]{1,16}) (/[^ ]*) HTTP/1\\.[01]")
        private val HEADER = Regex("([!#$%&'*+.^_`|~0-9A-Za-z-]+):(.*)")
        private val LISTS = setOf("accept", "accept-encoding", "accept-language", "cache-control", "via", "x-forwarded-for")
    }
}
