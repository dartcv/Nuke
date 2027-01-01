package me.dartcv.nuke.query.cache

import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryStatus
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** [generation] changes with every write, so that a scan can tell whether the cache was replaced meanwhile. */
data class CacheSnapshot(val identity: String?, val generation: Long, val entries: Map<String, QueryEntry>)

/** Query results on disk (docs/06 section 6), shared by the host's processes. Only descriptors are stored. */
class QueryCache(private val file: AtomicFile) {
    /** Empty when the file is missing, damaged or of another schema. */
    fun read(): CacheSnapshot = parse(file.read())

    /** Writes nothing and returns false when the cache was saved or cleared since [expectedGeneration] was read. */
    fun save(expectedGeneration: Long, identity: String?, entries: Map<String, QueryEntry>): Boolean = try {
        file.update { text ->
            if (parse(text).generation != expectedGeneration) throw Outdated()
            format(CacheSnapshot(identity, expectedGeneration + 1, entries))
        }
        true
    } catch (_: Outdated) {
        false
    }

    fun clear() {
        file.update { format(CacheSnapshot(null, parse(it).generation + 1, emptyMap())) }
    }

    /** Leaves AtomicFile.update before it writes. */
    private class Outdated : RuntimeException()

    private fun format(snapshot: CacheSnapshot): String {
        val entries = JSONObject()
        for ((id, entry) in snapshot.entries) {
            val json = JSONObject().put("v", entry.version).put("status", entry.status.name)
            if (entry.result.isNotEmpty()) json.put("result", JSONArray(entry.result))
            if (entry.count != 0) json.put("count", entry.count)
            entry.cause?.let { json.put("cause", it) }
            entries.put(id, json)
        }
        return JSONObject().put("schema", SCHEMA).put("identity", snapshot.identity ?: JSONObject.NULL)
            .put("generation", snapshot.generation).put("entries", entries).toString()
    }

    private fun parse(text: String?): CacheSnapshot {
        try {
            val json = JSONObject(text ?: return EMPTY)
            if (json.getInt("schema") != SCHEMA) return EMPTY
            val stored = json.getJSONObject("entries")
            val entries = LinkedHashMap<String, QueryEntry>()
            for (id in stored.keys()) entry(stored.opt(id))?.let { entries[id] = it }
            return CacheSnapshot(json.opt("identity") as? String, json.getLong("generation"), entries)
        } catch (_: JSONException) {
            return EMPTY
        }
    }

    /** Null, which means "scan again", for anything this version would not have written. */
    private fun entry(value: Any?): QueryEntry? {
        val json = value as? JSONObject ?: return null
        val version = json.opt("v") as? Int ?: return null
        val status = QueryStatus.entries.firstOrNull { it.name == json.opt("status") } ?: return null
        val array = json.optJSONArray("result")
        val result = List(array?.length() ?: 0) { array!!.opt(it) as? String ?: return null }
        return QueryEntry(version, status, result, json.optInt("count"), json.opt("cause") as? String)
    }

    private companion object {
        const val SCHEMA = 1
        val EMPTY = CacheSnapshot(null, 0, emptyMap())
    }
}
