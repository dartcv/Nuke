package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.mcp.McpTool
import me.dartcv.nuke.mcp.Scope
import me.dartcv.nuke.mcp.Token
import me.dartcv.nuke.mcp.ToolProvider
import me.dartcv.nuke.mcp.ToolResult
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONObject

/**
 * The management endpoints as tools, for tokens with the admin scope (docs/09 section 8). Features act on the account and
 * their options name friends, so this must not be a way around the other limits of a token.
 */
internal class ModuleTools(private val endpoints: Map<String, Endpoint>) : ToolProvider {
    override fun tools(token: Token): List<McpTool> {
        val scopes = token.spec.scopes
        if (Scope.ADMIN !in scopes || token.spec.peers != null) return emptyList()
        return endpoints.filter { (id, e) -> e.audience != Audience.UI_ONLY && id !in token.spec.deny && (if (e.write) Scope.WRITE else Scope.READ) in scopes }.map { (id, e) ->
            McpTool(id.replace('.', '_'), null, e.summary, JSONObject(e.input), null, !e.write, false) { call(id, e, it) }
        }
    }

    private fun call(id: String, endpoint: Endpoint, input: JSONObject): ToolResult = try {
        ToolResult(endpoint.call(id, input), false)
    } catch (e: BridgeError) {
        ToolResult(JSONObject().put("code", e.code).put("message", e.message).put("retryable", false), true)
    }
}
