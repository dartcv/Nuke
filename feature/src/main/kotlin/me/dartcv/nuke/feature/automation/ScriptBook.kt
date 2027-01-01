package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.feature.common.JsonBook
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A script of the user's: it hears of messages in [chats] only, and may use [tools] only there. */
internal data class Script(val id: Long, val name: String, val code: String, val chats: List<String>, val tools: Set<Tool>, val isOn: Boolean)

/** The scripts, on disk. Waits for files. */
internal class ScriptBook(file: File) {
    private val book = JsonBook(file, ::JSONObject)

    fun all(): List<Script> = listOf(book.read())

    /** Adds [script], or puts it in the place of the one with its id. */
    fun put(script: Script): Script {
        var stored = script
        change { all ->
            stored = if (script.id != 0L) script else script.copy(id = (all.maxOfOrNull { it.id } ?: 0) + 1)
            if (all.any { it.id == stored.id }) all.map { if (it.id == stored.id) stored else it } else all + stored
        }
        return stored
    }

    fun remove(id: Long) = change { all -> all.filter { it.id != id } }

    private fun change(action: (List<Script>) -> List<Script>) = book.change { json -> json.put(SCRIPTS, JSONArray(action(listOf(json)).map(::toJson))) }

    private fun listOf(json: JSONObject): List<Script> = json.optJSONArray(SCRIPTS)?.let { scripts ->
        List(scripts.length()) { i ->
            scripts.getJSONObject(i).run {
                val tools = strings("tools").mapNotNull { name -> Tool.entries.firstOrNull { it.name == name } }.toSet()
                Script(getLong("id"), getString("name"), getString("code"), strings("chats"), tools, getBoolean("isOn"))
            }
        }
    }.orEmpty()

    private fun JSONObject.strings(key: String): List<String> = getJSONArray(key).let { List(it.length(), it::getString) }

    private fun toJson(it: Script) = JSONObject().put("id", it.id).put("name", it.name).put("code", it.code)
        .put("chats", JSONArray(it.chats)).put("tools", JSONArray(it.tools.map(Tool::name))).put("isOn", it.isOn)

    private companion object {
        const val SCRIPTS = "scripts"
    }
}
