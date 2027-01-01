package me.dartcv.nuke.assembly

import me.dartcv.nuke.ui.bridge.BridgeBackend
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/** Connects the settings page to the management endpoints and to the module's notifications. */
internal class AppBridgeBackend(
    private val endpoints: () -> JSONArray,
    private val call: (id: String, input: JSONObject) -> JSONObject,
    private val info: Map<String, Any?>,
    private val language: () -> String,
    private val strings: () -> Map<String, String>,
) : BridgeBackend {
    private val listeners = CopyOnWriteArrayList<(String, JSONObject) -> Unit>()

    override fun init(): JSONObject =
        JSONObject().put("info", JSONObject(info)).put("language", language()).put("strings", JSONObject(strings()))

    override fun list(): JSONArray = endpoints()

    override fun call(id: String, input: JSONObject): JSONObject = call.invoke(id, input)

    override fun addListener(listener: (method: String, params: JSONObject) -> Unit): () -> Unit {
        listeners += listener
        return { listeners -= listener }
    }

    fun emit(method: String) = listeners.forEach { it(method, JSONObject()) }
}
