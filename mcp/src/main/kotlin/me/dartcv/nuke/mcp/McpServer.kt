package me.dartcv.nuke.mcp

import me.dartcv.nuke.runtime.log.Log
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.Semaphore
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Serves POST /mcp, one request for each connection (docs/09 section 3). Tokens are checked before a body is read.
 * Connections without a token yet can only push out one another: those with one have their own share of [CONNECTIONS].
 */
class McpServer(
    private val store: McpStore,
    private val protocol: McpProtocol,
    private val headTimeoutMs: Int = 3_000,
    private val readTimeoutMs: Int = 10_000,
    private val writeTimeoutMs: Int = 10_000,
) {
    private class Running(val socket: ServerSocket, val accepts: (InetAddress) -> Boolean, val threads: ThreadPoolExecutor, val timer: ScheduledExecutorService) {
        @Volatile var stopped = false
        lateinit var acceptor: Thread
        val tools = Semaphore(TOOLS, true)

        /** Bytes that large bodies may take at once: decoding one needs several times its size of WeChat's memory. */
        val room = Semaphore(HttpRequestReader.MAX_BODY, true)

        // Both guarded by this object. Strangers have not shown a token; the oldest is first.
        val strangers = LinkedHashSet<Socket>()
        val clients = HashSet<Socket>()

        /** Makes room by closing the stranger that has waited longest. */
        @Synchronized
        fun enter(connection: Socket): Boolean {
            if (stopped) return false
            if (strangers.size + clients.size >= CONNECTIONS) strangers.firstOrNull()?.let {
                strangers -= it
                closeQuietly(it)
            }
            return strangers.add(connection)
        }

        /** False when there are too many clients. */
        @Synchronized
        fun admit(connection: Socket): Boolean = clients.size < CLIENTS && strangers.remove(connection) && clients.add(connection)

        @Synchronized
        fun leave(connection: Socket) {
            strangers -= connection
            clients -= connection
        }

        @Synchronized
        fun close() {
            stopped = true
            (strangers + clients).forEach(::closeQuietly)
        }
    }

    private var running: Running? = null

    // The times of each token's requests within the last minute.
    private val requests = HashMap<String, ArrayDeque<Long>>()

    /** The port in use; 0 while stopped. */
    val port: Int @Synchronized get() = running?.socket?.localPort ?: 0

    /** Connections that are open now. */
    internal val connections: Int @Synchronized get() = running?.let { synchronized(it) { it.strangers.size + it.clients.size } } ?: 0

    /**
     * Port 0 takes a free one. [accepts] sees the address of this device that a connection came to. Throws IOException
     * when the address or the port cannot be used.
     */
    @Synchronized
    fun start(address: InetAddress, port: Int, accepts: (InetAddress) -> Boolean = { true }) {
        check(running == null) { "The server runs already" }
        val socket = ServerSocket()
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(address, port), 16)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
        // Twice the connections: those that were closed need a moment to leave.
        val threads = ThreadPoolExecutor(0, 2 * CONNECTIONS, 10, TimeUnit.SECONDS, SynchronousQueue()) { daemon("nuke-mcp-worker", it) }
        val now = Running(socket, accepts, threads, Executors.newSingleThreadScheduledExecutor { daemon("nuke-mcp-timer", it) })
        running = now
        now.acceptor = daemon("nuke-mcp-accept") { accept(now) }.apply { start() }
    }

    /** Ends every connection; tools that run already finish without an audience. Nothing connects any more once it returns. */
    @Synchronized
    fun stop() {
        val now = running ?: return
        running = null
        now.close()
        now.socket.close()
        now.threads.shutdownNow()
        now.timer.shutdownNow()
        // The system goes on taking connections until this thread has left accept(), although the socket is closed.
        now.acceptor.join(ACCEPTOR_ENDS_MS)
    }

    private fun accept(now: Running) {
        while (!now.stopped) {
            val connection = try {
                now.socket.accept()
            } catch (e: IOException) {
                if (now.stopped) return
                // Out of file descriptors, for example.
                Log.w("mcp_accept_failed", e)
                Thread.sleep(200)
                continue
            }
            if (!now.enter(connection)) {
                closeQuietly(connection)
                return
            }
            try {
                now.threads.execute {
                    try {
                        if (now.accepts(connection.localAddress)) serve(now, connection)
                    } catch (_: IOException) {
                        // The client went away, or somebody else took its place.
                    } catch (e: RuntimeException) {
                        if (!now.stopped) Log.e("mcp_connection_failed error=${e.javaClass.name}")
                    } catch (_: OutOfMemoryError) {
                        Log.e("mcp_out_of_memory")
                    } catch (_: InterruptedException) {
                        // The server stops.
                    } finally {
                        closeQuietly(connection)
                        now.leave(connection)
                    }
                }
            } catch (_: RejectedExecutionException) {
                closeQuietly(connection)
                now.leave(connection)
            }
        }
    }

    private fun serve(now: Running, connection: Socket) {
        val reader = HttpRequestReader(connection, headTimeoutMs, readTimeoutMs)
        val (status, header, body) = try {
            val head = reader.head()
            val token = admit(head)
            if (!now.admit(connection)) throw busy()
            val length = reader.length(head)
            val share = if (length > SMALL) length else 0
            if (!now.room.tryAcquire(share, readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)) throw busy()
            val answer = try {
                val text = reader.body(head, length)
                if (!now.tools.tryAcquire(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)) throw busy()
                try {
                    protocol.handle(token, head.headers, text)
                } finally {
                    now.tools.release()
                }
            } finally {
                now.room.release(share)
            }
            Triple(answer.status, null, answer.body)
        } catch (e: HttpError) {
            Triple(e.status, e.header, null)
        } catch (_: OutOfMemoryError) {
            // What it was for is garbage by now; WeChat must not end with it.
            Log.e("mcp_out_of_memory")
            busy().let { Triple(it.status, it.header, null) }
        }
        val bytes = body?.toByteArray() ?: ByteArray(0)
        val head = buildString {
            append("HTTP/1.1 $status ${REASONS[status] ?: "Error"}\r\n")
            if (body != null) append("Content-Type: application/json\r\n")
            if (header != null) append("$header\r\n")
            append("Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
        }
        // A socket's own time limit does not cover writing.
        val limit = now.timer.schedule({ closeQuietly(connection) }, writeTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
        try {
            connection.getOutputStream().apply {
                write(head.toByteArray())
                write(bytes)
                flush()
            }
            linger(connection)
        } finally {
            limit.cancel(false)
        }
    }

    private fun busy() = HttpError(503, "Too many requests at once", "Retry-After: 5")

    /** Whoever closes with unread input resets the connection, and the client may lose the answer. */
    private fun linger(connection: Socket) {
        connection.shutdownOutput()
        connection.soTimeout = 200
        val end = System.nanoTime() + 1_000_000_000
        val rest = ByteArray(4096)
        while (System.nanoTime() < end && connection.getInputStream().read(rest) >= 0) Unit
    }

    private fun admit(head: HttpHead): Token {
        // Browsers send it; no web page has business here, whatever name it reached this address by.
        if ("origin" in head.headers) throw HttpError(403, "Web pages may not connect")
        if (head.path != "/mcp") throw HttpError(404, "There is only /mcp")
        if (head.method != "POST") throw HttpError(405, "Use POST", "Allow: POST")
        val credentials = head.headers["authorization"].orEmpty()
        val token = credentials.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.let { store.authenticate(it.substring(7).trim()) }
            ?: throw HttpError(401, "A valid token is needed", "WWW-Authenticate: Bearer")
        if (!mayAsk(token)) throw HttpError(429, "Too many requests", "Retry-After: 60")
        if (head.headers["content-type"].orEmpty().substringBefore(';').trim().lowercase() != "application/json") throw HttpError(415, "Send application/json")
        return token
    }

    private fun mayAsk(token: Token): Boolean = synchronized(requests) {
        val now = System.nanoTime()
        val times = requests.getOrPut(token.id) { ArrayDeque() }
        while (times.isNotEmpty() && now - times.first() >= 60_000_000_000) times.removeFirst()
        if (times.size >= token.spec.callsPerMinute) return false
        times += now
        true
    }

    private fun daemon(name: String, work: Runnable) = Thread(work, name).apply { isDaemon = true }

    private companion object {
        const val ACCEPTOR_ENDS_MS = 1_000L

        /** Tools that run at once. */
        const val TOOLS = 4
        const val CONNECTIONS = 32

        /** A body of so many bytes needs no share of the room. */
        const val SMALL = 64 * 1024
        const val CLIENTS = 16

        fun closeQuietly(connection: Socket) = try {
            connection.close()
        } catch (_: IOException) {
        }

        val REASONS = mapOf(
            200 to "OK", 202 to "Accepted", 400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed",
            408 to "Request Timeout", 411 to "Length Required", 413 to "Content Too Large", 415 to "Unsupported Media Type", 429 to "Too Many Requests",
            431 to "Request Header Fields Too Large", 501 to "Not Implemented", 503 to "Service Unavailable",
        )
    }
}
