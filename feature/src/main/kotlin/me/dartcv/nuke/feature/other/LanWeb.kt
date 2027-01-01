package me.dartcv.nuke.feature.other

import android.os.Build
import android.os.Process
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.secretOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.log.Log

/**
 * Runs a small web page with the process's basic state on the phone's network. By default it listens on the loopback
 * address only, which adb forward reaches from a computer; listening on the local network needs an explicit switch and
 * a token. It shows no chats, options or messages.
 */
@Feature(id = "other.lan_web", category = Category.OTHER, hotToggle = true)
object LanWeb : FeatureEntry {
    val port = intOption(default = 8080, range = 1024..65535)
    val allowLan = boolOption(default = false)
    val token = secretOption(maxLength = 64)

    override fun FeatureScope.install() {
        val generation = java.util.concurrent.atomic.AtomicInteger(0)
        val serverRef = AtomicReference<ServerSocket?>()

        fun stop() {
            generation.incrementAndGet()
            serverRef.getAndSet(null)?.let { runCatching { it.close() } }
        }
        fun start() {
            stop()
            val mine = generation.incrementAndGet()
            val address = if (config[allowLan]) "0.0.0.0" else "127.0.0.1"
            val port = config[port]
            background {
                val server = runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(InetAddress.getByName(address), port))
                    }
                }.getOrNull()
                if (server == null) {
                    Log.w("lan_web bind failed on $address:$port", null)
                    return@background
                }
                if (generation.get() != mine || isClosed) {
                    runCatching { server.close() }
                    return@background
                }
                serverRef.set(server)
                try {
                    while (generation.get() == mine && !isClosed) {
                        val client = try {
                            server.accept()
                        } catch (_: Throwable) {
                            if (generation.get() != mine || isClosed) break else continue
                        }
                        Thread({ serve(client, config[token]) }, "nuke-lan-web").apply { isDaemon = true }.start()
                    }
                } finally {
                    serverRef.compareAndSet(server, null)
                    runCatching { server.close() }
                }
            }
        }

        start()
        config.onChange { if (!isClosed) start() }
        onClose { stop() }
    }

    private fun serve(client: java.net.Socket, secret: String) {
        client.use { socket ->
            socket.soTimeout = 3_000
            val reader = runCatching { BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1)) }.getOrNull() ?: return
            val line = runCatching { reader.readLine() }.getOrNull() ?: return
            val parts = line.split(' ')
            val method = parts.getOrNull(0) ?: return
            val target = parts.getOrNull(1) ?: return
            // Drain headers, bounded; the server handles one small request per connection.
            var headerBytes = 0
            while (true) {
                val header = runCatching { reader.readLine() }.getOrNull() ?: break
                headerBytes += header.length + 2
                if (headerBytes > 16 * 1024) return
                if (header.isEmpty()) break
            }
            val (path, query) = splitTarget(target)
            val out = socket.getOutputStream()
            if (secret.isNotEmpty() && tokenOf(query) != secret) {
                respond(out, 401, "text/plain; charset=utf-8", Strings.get(R.string.feature_other_lan_web_unauthorized))
                return
            }
            when {
                method == "GET" && path == "/" -> respond(out, 200, "text/html; charset=utf-8", page())
                method == "GET" && path == "/api/info" -> respond(out, 200, "application/json; charset=utf-8", infoJson())
                method == "GET" && path == "/api/ping" -> respond(out, 200, "application/json; charset=utf-8", "{\"pong\":true}")
                else -> respond(out, 404, "text/plain; charset=utf-8", "not found")
            }
        }
    }

    private fun page(): String {
        val title = Strings.get(R.string.feature_other_lan_web_page_title)
        val heading = Strings.get(R.string.feature_other_lan_web_page_heading)
        val text = Strings.get(R.string.feature_other_lan_web_page_text)
        return """
            <!doctype html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$title</title>
            <style>body{font-family:sans-serif;margin:2rem;line-height:1.5}pre{background:#f4f4f4;padding:1rem;border-radius:8px;overflow:auto}</style>
            </head><body>
            <h1>$heading</h1>
            <p>$text</p>
            <pre id="info"></pre>
            <script>fetch('/api/info').then(r=>r.json()).then(j=>{document.getElementById('info').textContent=JSON.stringify(j,null,2)})</script>
            </body></html>
        """.trimIndent()
    }

    private fun infoJson(): String {
        val items = listOf(
            "android" to Build.VERSION.RELEASE,
            "sdk" to Build.VERSION.SDK_INT.toString(),
            "device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "abi" to Build.SUPPORTED_ABIS.joinToString(","),
            "pid" to Process.myPid().toString(),
            "uid" to Process.myUid().toString(),
        )
        return items.joinToString(",", "{", "}") { (key, value) -> "\"$key\":\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
    }

    private fun respond(out: java.io.OutputStream, code: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        val writer = OutputStreamWriter(out, Charsets.ISO_8859_1)
        writer.write("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n")
        writer.flush()
        out.write(bytes)
        out.flush()
    }
}

/** Splits a request target into its path and the query without '?' and the fragment. */
internal fun splitTarget(target: String): Pair<String, String> {
    val withoutFragment = target.substringBefore('#')
    val index = withoutFragment.indexOf('?')
    return if (index < 0) withoutFragment to "" else withoutFragment.substring(0, index) to withoutFragment.substring(index + 1)
}

/** The value of `token` in a query string, decoded loosely; null when there is none. */
internal fun tokenOf(query: String): String? = query.split('&').firstNotNullOfOrNull { part ->
    val pair = part.split('=', limit = 2)
    if (pair.size == 2 && pair[0] == "token") java.net.URLDecoder.decode(pair[1], "UTF-8").takeIf { it.isNotEmpty() } else null
}
