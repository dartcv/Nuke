package me.dartcv.nuke.ui

import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** What the page does with the files of [tray], as `ui.tray` names it (docs/10 section 12). Worker threads. */
internal class TrayCalls(private val tray: FileTray) {
    /** Whatever changes the files or packs gives all of them as they are then. */
    fun call(action: String, params: JSONObject): Any = try {
        when (action) {
            "read" -> state()
            "pictures" -> JSONObject(tray.pictures(params.files()))
            "lengths" -> JSONObject(tray.lengths(params.files()))
            "send" -> done { tray.send(params.text("file")) }
            "play" -> tray.play(params.text("file"))
            "stop" -> done { tray.stop() }
            "show" -> done { tray.shown = params.text("pack") }
            "switch" -> done { tray.switch(params.text("key"), params.opt("on") as? Boolean ?: throw invalid("on must be a boolean")) }
            "add" -> done { tray.add(params.text("pack")) }
            "move" -> tray.move(params.files(), params.text("pack")).let { state() }
            "remove" -> tray.remove(params.files()).let { state() }
            "rename" -> tray.rename(params.text("file"), params.text("name")).let { state() }
            "add_pack" -> showing(tray.addPack(params.text("name")))
            "rename_pack" -> showing(tray.renamePack(params.text("pack"), params.text("name")))
            "remove_pack" -> tray.removePack(params.text("pack")).let { showing(FileTray.FIRST) }
            else -> throw invalid("Unknown action: $action")
        }
    } catch (_: IOException) {
        // What the system says about it has the user's names of the files, and errors go into the log.
        throw BridgeError("NOT_FOUND", "The file cannot be used")
    }

    private fun showing(pack: String): JSONObject {
        tray.shown = pack
        return state()
    }

    private fun state(): JSONObject {
        val packs = tray.packs()
        return JSONObject()
            .put("packs", JSONArray(packs.map { pack -> JSONObject().put("id", pack.id).put("files", JSONArray(pack.files.map { JSONObject().put("id", it.id).put("name", it.name) })) }))
            .put("shown", tray.shown.takeIf { shown -> packs.any { it.id == shown } } ?: FileTray.FIRST)
            .put("switches", JSONObject(tray.switches()))
    }

    private fun done(action: () -> Unit): Any = action().let { JSONObject.NULL }

    private fun JSONObject.text(key: String): String = opt(key) as? String ?: throw invalid("$key must be a string")

    private fun JSONObject.files(): List<String> {
        val files = optJSONArray("files") ?: throw invalid("files must be a list")
        return List(files.length()) { files.opt(it) as? String ?: throw invalid("files must hold strings only") }
    }

    private fun invalid(message: String) = BridgeError("INVALID_ARGUMENT", message)
}
