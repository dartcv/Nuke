package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.runtime.log.Log
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONArray
import org.json.JSONObject

/** One of the module.* endpoints. [summary] and [input], a JSON Schema, are for MCP clients. */
internal class Endpoint(
    val write: Boolean,
    val audience: Audience,
    val summary: String,
    val input: String,
    val run: (JSONObject) -> Map<String, Any?>,
) {
    /** Turns what [run] throws into a [BridgeError]. */
    fun call(id: String, input: JSONObject): JSONObject = try {
        JSONObject(run(input))
    } catch (e: BridgeError) {
        throw e
    } catch (e: IllegalArgumentException) {
        throw BridgeError("INVALID_ARGUMENT", e.message ?: "Invalid argument")
    } catch (t: Throwable) {
        if (t is VirtualMachineError && t !is StackOverflowError) throw t
        Log.e("endpoint_failed id=$id", t)
        throw BridgeError("INTERNAL", t.toString())
    }
}

/** What the page is told about them. */
internal fun Map<String, Endpoint>.toJson() =
    JSONArray(map { (id, endpoint) -> JSONObject().put("id", id).put("effect", if (endpoint.write) "WRITE" else "READ") })

internal inline fun <reified T> JSONObject.required(key: String): T =
    requireNotNull(opt(key) as? T) { "$key must be a ${T::class.java.simpleName}" }

/** Null when [key] is missing; a value of another type is an error. */
internal inline fun <reified T> JSONObject.given(key: String): T? = if (has(key)) required<T>(key) else null

/** [value] with org.json's containers as lists and maps. */
internal fun plain(value: Any?): Any? = when (value) {
    is JSONArray -> value.values().map(::plain)
    is JSONObject -> value.keys().asSequence().associateWith { plain(value.opt(it)) }
    JSONObject.NULL -> null
    else -> value
}

internal fun JSONArray.values(): List<Any> = (0 until length()).map(::get)
