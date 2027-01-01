package me.dartcv.nuke.host.storage

import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What a feature did on its own, newest first, for the user to look at; in the feature's [folder]. Waits for files. */
class RecordBook(folder: File, private val now: () -> Long = System::currentTimeMillis) {
    enum class Outcome { DONE, FAILED, UNKNOWN }

    data class Entry(val id: Long, val time: Long, val title: String, val outcome: Outcome, val detail: String)

    private val file = AtomicFile(File(folder, "records.json"))

    val isEmpty: Boolean get() = !file.file.isFile

    fun all(): List<Entry> = parse(file.read())

    /** Returns the id for [finish]. Something that is about to be done is UNKNOWN until its end is known. */
    fun add(title: String, outcome: Outcome, detail: String = ""): Long {
        var id = 0L
        change { all ->
            id = (all.maxOfOrNull { it.id } ?: 0) + 1
            listOf(Entry(id, now(), title, outcome, detail.take(MAX_DETAIL))) + all
        }
        return id
    }

    fun finish(id: Long, outcome: Outcome, detail: String = "") =
        change { all -> all.map { if (it.id == id) it.copy(outcome = outcome, detail = detail.take(MAX_DETAIL)) else it } }

    fun clear() {
        file.file.delete()
    }

    /** What fails again and again for the same reason is there once, with its last time. */
    private fun change(action: (List<Entry>) -> List<Entry>) {
        file.update { text ->
            val entries = action(parse(text)).distinctBy { if (it.outcome == Outcome.FAILED) it.title to it.detail else it.id }.take(MAX_ENTRIES)
            JSONArray(entries.map { JSONObject().put("id", it.id).put("time", it.time).put("title", it.title).put("outcome", it.outcome.name).put("detail", it.detail) }).toString()
        }
    }

    /** Records are only to look at, so damaged ones are none. */
    private fun parse(text: String?): List<Entry> = try {
        val array = JSONArray(text ?: "[]")
        (0 until array.length()).map(array::getJSONObject).map {
            Entry(it.getLong("id"), it.getLong("time"), it.getString("title"), Outcome.valueOf(it.getString("outcome")), it.getString("detail"))
        }
    } catch (_: JSONException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private companion object {
        const val MAX_ENTRIES = 200
        const val MAX_DETAIL = 300
    }
}
