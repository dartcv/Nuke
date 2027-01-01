package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.codec.StrictJson
import java.math.BigInteger
import org.json.JSONArray
import org.json.JSONObject

/** [body] is JSON, or null for an answer without one. */
class McpResponse(val status: Int, val body: String?)

/**
 * One JSON-RPC message in, one out. Serves both generations of MCP at once: 2026-07-28, where each request stands alone,
 * and the two versions before it, which shake hands first. No sessions, streams, prompts or resources.
 */
class McpProtocol(
    private val providers: List<ToolProvider>,
    private val moduleVersion: String,
    /** Hears of every call: token, tool, result code and milliseconds; never of what was sent or returned. */
    private val onCall: (Token, String, String, Long) -> Unit = { _, _, _, _ -> },
    /** Why a token may do nothing at the moment; null when it may. */
    private val refusal: (Token) -> String? = { null },
    private val onProblem: (Throwable) -> Unit,
) {
    private class Failure(val code: Int, message: String, val status: Int, val data: JSONObject? = null) : Exception(message)

    /** [headers] have lower-case names. Blocks while a tool runs. */
    fun handle(token: Token, headers: Map<String, String>, body: String): McpResponse {
        val message = try {
            StrictJson.parseObject(body)
        } catch (e: DecodeException) {
            val batch = body.trimStart().startsWith("[")
            return error(null, Failure(if (batch) INVALID_REQUEST else PARSE_ERROR, if (batch) "Batches are not supported" else e.message!!, 400))
        }
        val id = message.opt("id")
        val isRequest = message.has("id")
        return try {
            if (message.opt("jsonrpc") != "2.0") throw invalid("jsonrpc must be \"2.0\"")
            // An answer to a request, which this server never makes.
            if (!message.has("method") && (message.has("result") || message.has("error"))) return McpResponse(202, null)
            val method = message.opt("method") as? String ?: throw invalid("method must be a string")
            if (isRequest && id !is String && id !is Int && id !is Long && id !is BigInteger) throw invalid("id must be a string or an integer")
            val params = if (message.has("params")) message.opt("params") as? JSONObject ?: throw invalid("params must be an object") else JSONObject()
            if (!isRequest) return McpResponse(202, null)
            val named = params.optJSONObject("_meta")?.opt(META_VERSION)
            val result = if (named != null || headers[VERSION_HEADER] == MODERN) modern(token, headers, method, params, named) else legacy(token, headers, method, params)
            answer(id!!, result)
        } catch (e: Failure) {
            error(id.takeIf { it is String || it is Number }, e)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            // Its text may quote what the tool worked on.
            onProblem(t)
            error(id, Failure(INTERNAL, "Internal error", 200))
        }
    }

    private fun modern(token: Token, headers: Map<String, String>, method: String, params: JSONObject, version: Any?): JSONObject {
        if (version !is String) throw Failure(INVALID_PARAMS, "_meta must name $META_VERSION", 400)
        if (headers[VERSION_HEADER] != version) throw mismatch("MCP-Protocol-Version")
        if (version != MODERN) throw unsupported(version)
        if (params.getJSONObject("_meta").opt(META_CAPABILITIES) !is JSONObject) throw Failure(INVALID_PARAMS, "_meta must contain $META_CAPABILITIES", 400)
        if (headers["mcp-method"] != method) throw mismatch("Mcp-Method")
        if (method == "tools/call" && headers["mcp-name"] != params.opt("name")) throw mismatch("Mcp-Name")
        val result = when (method) {
            "server/discover" -> JSONObject().put("supportedVersions", JSONArray(VERSIONS)).put("capabilities", capabilities()).private(60_000)
            // What works changes with scans, locks and switches.
            "tools/list" -> list(token, params).private(5_000)
            "tools/call" -> call(token, params)
            else -> throw Failure(METHOD_NOT_FOUND, "There is no method $method", 404)
        }
        return result.put("resultType", "complete").put("_meta", JSONObject().put("io.modelcontextprotocol/serverInfo", serverInfo()))
    }

    private fun legacy(token: Token, headers: Map<String, String>, method: String, params: JSONObject): JSONObject {
        if (method == "initialize") {
            val asked = params.opt("protocolVersion") as? String ?: throw Failure(INVALID_PARAMS, "protocolVersion must be a string", 200)
            return JSONObject().put("protocolVersion", if (asked in LEGACY) asked else LEGACY.first()).put("capabilities", capabilities()).put("serverInfo", serverInfo())
        }
        val version = headers[VERSION_HEADER]
        if (version !in LEGACY) throw unsupported(version)
        return when (method) {
            "ping" -> JSONObject()
            "tools/list" -> list(token, params)
            "tools/call" -> call(token, params)
            else -> throw Failure(METHOD_NOT_FOUND, "There is no method $method", 200)
        }
    }

    private fun tools(token: Token): List<McpTool> {
        refusal(token)?.let { throw Failure(INVALID_REQUEST, it, 200) }
        return providers.flatMap { it.tools(token) }.sortedBy { it.name }
    }

    private fun list(token: Token, params: JSONObject): JSONObject {
        if (params.has("cursor")) throw Failure(INVALID_PARAMS, "There are no further pages", 200)
        return JSONObject().put("tools", JSONArray(tools(token).map { t ->
            JSONObject().put("name", t.name).put("title", t.title).put("description", t.description).put("inputSchema", t.inputSchema)
                .put("outputSchema", t.outputSchema)
                .put("annotations", JSONObject().put("readOnlyHint", t.readOnly).put("destructiveHint", t.destructive))
        }))
    }

    private fun call(token: Token, params: JSONObject): JSONObject {
        val name = params.opt("name") as? String ?: throw Failure(INVALID_PARAMS, "name must be a string", 200)
        val arguments = if (params.has("arguments")) params.opt("arguments") as? JSONObject ?: throw Failure(INVALID_PARAMS, "arguments must be an object", 200) else JSONObject()
        // Also for a tool that this token may not use: it learns nothing about it.
        val tool = tools(token).firstOrNull { it.name == name } ?: throw Failure(INVALID_PARAMS, "Unknown tool: ${name.take(128)}", 200)
        val start = System.nanoTime()
        var code = "INTERNAL"
        val result = try {
            tool.call(arguments).also { code = if (it.isError) it.value.opt("code").toString() else "OK" }
        } finally {
            onCall(token, tool.name, code, (System.nanoTime() - start) / 1_000_000)
        }
        val text = result.value.toString()
        if (text.toByteArray().size > MAX_RESULT) {
            return toolResult(JSONObject().put("code", "RESULT_TOO_LARGE").put("message", "The call went through, but its result is too large").put("retryable", false), true)
        }
        return toolResult(result.value, result.isError)
    }

    /** Older clients read the text; a large result is not sent twice. */
    private fun toolResult(value: JSONObject, isError: Boolean): JSONObject {
        val text = value.toString().takeIf { it.length <= MAX_TEXT } ?: "The result is in structuredContent."
        return JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text))).put("structuredContent", value).put("isError", isError)
    }

    private fun capabilities() = JSONObject().put("tools", JSONObject())
    private fun serverInfo() = JSONObject().put("name", "nuke").put("version", moduleVersion)
    private fun JSONObject.private(ttlMs: Int) = put("ttlMs", ttlMs).put("cacheScope", "private")

    private fun invalid(message: String) = Failure(INVALID_REQUEST, message, 400)
    private fun mismatch(header: String) = Failure(HEADER_MISMATCH, "The header $header does not match the body", 400)
    private fun unsupported(version: String?) = Failure(
        UNSUPPORTED_VERSION, "Unsupported protocol version", 400,
        JSONObject().put("supported", JSONArray(VERSIONS)).put("requested", version?.take(64) ?: JSONObject.NULL),
    )

    private fun answer(id: Any, result: JSONObject) = McpResponse(200, JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString())

    private fun error(id: Any?, e: Failure): McpResponse {
        val error = JSONObject().put("code", e.code).put("message", e.message).put("data", e.data)
        return McpResponse(e.status, JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL).put("error", error).toString())
    }

    private companion object {
        const val MODERN = "2026-07-28"
        val LEGACY = listOf("2025-11-25", "2025-06-18")
        val VERSIONS = listOf(MODERN) + LEGACY
        const val VERSION_HEADER = "mcp-protocol-version"
        const val META_VERSION = "io.modelcontextprotocol/protocolVersion"
        const val META_CAPABILITIES = "io.modelcontextprotocol/clientCapabilities"

        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602
        const val INTERNAL = -32603
        const val HEADER_MISMATCH = -32020
        const val UNSUPPORTED_VERSION = -32022

        /** Bytes; leaves room for the rest of an answer of 1 MiB. */
        const val MAX_RESULT = 960 * 1024
        const val MAX_TEXT = 16 * 1024
    }
}
