package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONObject

/** What the page can do in the module's own app. There are no features: those live in the host's data. */
internal class OwnAppEndpoints(
    /** See [Activation.describe]. */
    private val status: () -> Map<String, Any?>,
    /** Whether the launcher shows the app, and the way to change that. */
    private val iconShown: () -> Boolean,
    private val showIcon: (Boolean) -> Unit,
    /** Opens the host with its settings page; false when the host is not installed. */
    private val openHost: () -> Boolean,
    /** Asks where to save the APK; false when no app can do that. */
    private val exportApk: () -> Boolean,
    others: Map<String, Endpoint>,
) {
    val endpoints: Map<String, Endpoint> = mapOf(
        "app.status.get" to own(write = false) { status() + ("iconShown" to iconShown()) },
        "app.icon.set" to own(write = true) { input ->
            showIcon(input.required("shown"))
            emptyMap()
        },
        "app.open_host" to own(write = true) { found(openHost(), "The host is not installed") },
        "app.export_apk" to own(write = true) { found(exportApk(), "No app can save files") },
    ) + others

    fun call(id: String, input: JSONObject): JSONObject =
        (endpoints[id] ?: throw BridgeError("NOT_FOUND", "Unknown endpoint: $id")).call(id, input)

    private fun found(done: Boolean, problem: String): Map<String, Any?> =
        if (done) emptyMap() else throw BridgeError("NOT_FOUND", problem)

    private fun own(write: Boolean, run: (JSONObject) -> Map<String, Any?>) = Endpoint(write, Audience.UI_ONLY, "", "{}", run)
}
