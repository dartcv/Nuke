package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import org.json.JSONArray
import org.json.JSONObject

/** Decides what a token may do (docs/09 section 5). [valid] is null for a token that no longer counts. */
class McpPolicy(private val valid: (tokenId: String) -> TokenSpec?, private val destructiveAllowed: (capabilityId: String) -> Boolean) {
    /** Messages come from other people, so reading them needs the user's own consent, which no scope or exception replaces. */
    fun mayCall(tokenId: String, id: String, audience: Audience, risk: Risk, inputSchema: String, outputSchema: String): Boolean {
        val spec = valid(tokenId) ?: return false
        if (id in spec.deny) return false
        val audienceOk = when (audience) {
            Audience.PUBLIC -> true
            Audience.ADMIN -> Scope.ADMIN in spec.scopes
            Audience.UI_ONLY -> false
        }
        val scopeOk = id in spec.allow || when (risk) {
            Risk.READ -> Scope.READ in spec.scopes
            Risk.WRITE -> Scope.WRITE in spec.scopes
            Risk.DESTRUCTIVE -> Scope.DESTRUCTIVE in spec.scopes
        }
        val allowed = audienceOk && scopeOk && (risk != Risk.DESTRUCTIVE || destructiveAllowed(id))
        if (!allowed) return false
        val output = JSONObject(outputSchema)
        if (!spec.messageEvents && isMarked(output, MESSAGE_MARK)) return false
        // What names no conversation could reach any: marking all as read, a raw packet, a list with other conversations in it.
        return spec.peers == null || isMarked(JSONObject(inputSchema), PEER_MARK) || risk == Risk.READ && !isMarked(output, PEER_MARK)
    }

    /** Whether every conversation in [input], which matches [schema], is within the token's reach. */
    fun mayTouch(tokenId: String, schema: JSONObject, input: JSONObject): Boolean {
        val spec = valid(tokenId) ?: return false
        return reaches(spec, schema, input)
    }

    fun maySee(spec: TokenSpec, schema: JSONObject, event: JSONObject): Boolean =
        Scope.READ in spec.scopes && (spec.messageEvents || !isMarked(schema, MESSAGE_MARK)) && reaches(spec, schema, event)

    private fun reaches(spec: TokenSpec, schema: JSONObject, value: JSONObject): Boolean {
        val allowed = spec.peers ?: return true
        if (!isMarked(schema, PEER_MARK)) return true
        val found = ArrayList<Peer?>()
        collect(schema, value, found)
        return found.isNotEmpty() && found.all { it in allowed }
    }

    /** Follows [schema] through [value]. A conversation that was left out may stand for all of them; it is found as null. */
    private fun collect(schema: JSONObject, value: Any?, found: MutableList<Peer?>) {
        if (schema.opt(PEER_MARK) == true && value is JSONObject) {
            val type = PeerType.entries.firstOrNull { it.name == value.opt("type") }
            val id = value.opt("id") as? String
            found += if (type != null && id != null) Peer(type, id) else null
        }
        for (key in ALTERNATIVES) schema.optJSONArray(key)?.let { all ->
            for (i in 0 until all.length()) all.optJSONObject(i)?.takeIf { fits(it, value) }?.let { collect(it, value, found) }
        }
        if (value is JSONObject) {
            val properties = schema.optJSONObject("properties")
            val others = schema.optJSONObject("additionalProperties")
            for (key in properties?.keys() ?: emptyList<String>().iterator()) if (value.isNull(key) && isPeer(properties!!.optJSONObject(key))) found += null
            for (key in value.keys()) (properties?.optJSONObject(key) ?: others)?.let { collect(it, value.opt(key), found) }
        }
        if (value is JSONArray) schema.optJSONObject("items")?.let { item ->
            for (i in 0 until value.length()) collect(item, value.opt(i), found)
        }
    }

    private fun isPeer(schema: JSONObject?): Boolean = schema != null && (schema.opt(PEER_MARK) == true || ALTERNATIVES.any { key ->
        val all = schema.optJSONArray(key) ?: return@any false
        (0 until all.length()).any { isPeer(all.optJSONObject(it)) }
    })

    /** False for a variant with another tag. */
    private fun fits(schema: JSONObject, value: Any?): Boolean {
        val properties = schema.optJSONObject("properties") ?: return true
        if (value !is JSONObject) return true
        return properties.keys().asSequence().all { key ->
            val tag = properties.optJSONObject(key)?.opt("const")
            tag == null || tag == value.opt(key)
        }
    }

    private companion object {
        fun isMarked(schema: Any?, mark: String): Boolean = when (schema) {
            is JSONObject -> schema.opt(mark) == true || schema.keys().asSequence().any { isMarked(schema.opt(it), mark) }
            is JSONArray -> (0 until schema.length()).any { isMarked(schema.opt(it), mark) }
            else -> false
        }

        /** Written by the KSP processor. */
        const val PEER_MARK = "x-peer"
        const val MESSAGE_MARK = "x-message-content"
        val ALTERNATIVES = listOf("oneOf", "anyOf")
    }
}
