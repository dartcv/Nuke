package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.feature.common.HttpFailure
import me.dartcv.nuke.feature.common.fetchText
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException

/** The model could not be asked. [message] is for the user and for the history; [detail], the server's own words, only for the user's eyes: it may repeat what was sent. */
internal class AiFailure(message: String, val detail: String = "") : IOException(message)

/** Something the model wants done; [input] is JSON that it wrote. */
internal class AiCall(val id: String, val tool: String, val input: String)

/** [message] is the answer as it came, for the next question. */
internal class AiAnswer(val text: String, val calls: List<AiCall>, val message: JSONObject)

/** What the model may ask for; [schema] is the JSON Schema of its input. */
internal class AiTool(val name: String, val summary: String, val schema: String)

/** A model at the provider of the user's choice, by the chat format that OpenAI made and most others speak, too. */
internal class AiClient(
    private val address: String,
    private val model: String,
    private val key: String,
    private val post: (url: String, headers: Map<String, String>, body: String) -> String = { url, headers, body -> fetchText(url, MAX_BYTES, TIMEOUT_MS, headers, body) },
) {
    /** Where the texts go. */
    val host: String get() = URI(address).host

    /** [messages] are as [said] makes them. Waits for the model, up to some minutes; nothing is tried twice. */
    @Throws(AiFailure::class)
    fun ask(messages: List<JSONObject>, tools: List<AiTool> = emptyList()): AiAnswer {
        val body = JSONObject().put("model", model).put("messages", JSONArray(messages)).put("stream", false)
        if (tools.isNotEmpty()) body.put("tools", JSONArray(tools.map(::toJson)))
        val headers = if (key.isEmpty()) emptyMap() else mapOf("Authorization" to "Bearer $key")
        val answer = try {
            post("${address.trimEnd('/')}/chat/completions", headers, body.toString())
        } catch (e: HttpFailure) {
            throw AiFailure(Strings.get(R.string.ai_refused, e.status), e.answer)
        } catch (_: IOException) {
            // Its text may name the address.
            throw AiFailure(Strings.get(R.string.ai_unreachable))
        }
        return try {
            read(JSONObject(answer).getJSONArray("choices").getJSONObject(0).getJSONObject("message"))
        } catch (_: JSONException) {
            throw AiFailure(Strings.get(R.string.ai_unreadable), answer.take(500))
        }
    }

    private fun read(message: JSONObject): AiAnswer {
        val calls = message.optJSONArray("tool_calls")?.let { all ->
            List(all.length()) { i -> all.getJSONObject(i).run { AiCall(getString("id"), getJSONObject("function").getString("name"), getJSONObject("function").getString("arguments")) } }
        }.orEmpty()
        val text = if (message.isNull("content")) "" else message.getString("content")
        // Some models think aloud first.
        return AiAnswer(text.replace(THOUGHTS, "").trim(), calls, message)
    }

    private fun toJson(tool: AiTool) = JSONObject().put("type", "function")
        .put("function", JSONObject().put("name", tool.name).put("description", tool.summary).put("parameters", JSONObject(tool.schema)))

    companion object {
        private const val MAX_BYTES = 1 shl 20
        private const val TIMEOUT_MS = 90_000
        private val THOUGHTS = Regex("^\\s*<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
        private val KEY = Regex("[!-~]*")

        fun said(role: String, text: String): JSONObject = JSONObject().put("role", role).put("content", text)

        /** Android repeats a header that it does not take in what it throws, so such a key must not get there. */
        fun isKey(text: String): Boolean = KEY.matches(text)

        /** Whether texts and the key may go to [address]: nobody on the way can read them, or the way does not leave the local network. */
        fun isSafe(address: String): Boolean {
            val uri = try {
                URI(address)
            } catch (_: URISyntaxException) {
                return false
            }
            val host = uri.host?.lowercase() ?: return false
            if (uri.userInfo != null || uri.query != null || uri.fragment != null) return false
            return uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true) && isLocal(host)
        }

        /** Goes by the address itself. What a name leads to is known only to who answers for it, except for names that mean this network. */
        private fun isLocal(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local") || host.startsWith("[")) return host in listOf("localhost", "[::1]") || host.endsWith(".local") || LOCAL_V6.containsMatchIn(host)
            val parts = host.split('.').map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return false }
            if (parts.size != 4) return false
            val (a, b) = parts
            return a == 127 || a == 10 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254
        }

        private val LOCAL_V6 = Regex("^\\[f[cd][0-9a-f]{2}:|^\\[fe[89ab][0-9a-f]:")
    }
}

/** The provider that the user set up, while `automation.ai_service` is on. The features that ask it read this anew for each question. */
internal object AiAccess {
    @Volatile var client: (() -> AiClient)? = null

    @Throws(AiFailure::class)
    fun get(): AiClient = (client ?: throw AiFailure(Strings.get(R.string.ai_missing)))()
}
