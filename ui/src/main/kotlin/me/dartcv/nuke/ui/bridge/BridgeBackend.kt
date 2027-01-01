package me.dartcv.nuke.ui.bridge

import org.json.JSONArray
import org.json.JSONObject

/** A failed call; [code] is an error code of docs/05 section 7 and [message] English technical detail. */
class BridgeError(val code: String, message: String) : Exception(message)

/** What the settings page can reach (docs/10 section 5); implemented in :app. */
interface BridgeBackend {
    /** Build and loader facts, language and string table; the page's first call. */
    fun init(): JSONObject

    /** The callable endpoints: [{id, effect}], effect being READ or WRITE. */
    fun list(): JSONArray

    /** Runs endpoint [id]; blocking, so never on the main thread. Fails with [BridgeError]. */
    fun call(id: String, input: JSONObject): JSONObject

    /** Notifications for the page, on any thread. Returns the function that removes [listener]. */
    fun addListener(listener: (method: String, params: JSONObject) -> Unit): () -> Unit
}
