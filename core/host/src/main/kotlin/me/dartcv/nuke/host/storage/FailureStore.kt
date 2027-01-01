package me.dartcv.nuke.host.storage

import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.loader.LoaderKind
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * diagnostics/failures.json: the latest record per subject, at most [LIMIT], shared by the host processes.
 * Writes work on the raw entries, so a record this build cannot decode (one from a newer build still running in another
 * process) is kept as it is; reads skip such records.
 */
class FailureStore(private val file: AtomicFile) {
    fun append(record: FailureRecord) {
        file.update { text ->
            val (same, others) = entries(text).partition {
                it.optString("ownerType") == record.ownerType.name && it.optString("ownerId") == record.ownerId
            }
            // A record that keeps a feature off must not give way to one that does not.
            val keepOld = !record.phase.locks && same.any { locks(it) }
            val kept = others + if (keepOld) same else listOf(encode(record))
            write(kept.sortedBy { it.optLong("timestamp") }.takeLast(LIMIT))
        }
    }

    fun all(): List<FailureRecord> = entries(file.read()).mapNotNull(::decode).sortedBy { it.timestamp }

    fun clear(ownerType: OwnerType? = null, ownerId: String? = null) {
        file.update { text ->
            write(
                if (ownerType == null && ownerId == null) emptyList()
                else entries(text).filterNot {
                    (ownerType == null || it.optString("ownerType") == ownerType.name) &&
                        (ownerId == null || it.optString("ownerId") == ownerId)
                },
            )
        }
    }

    /** A phase of a newer build counts as locking. */
    private fun locks(entry: JSONObject): Boolean =
        FailurePhase.entries.firstOrNull { it.name == entry.optString("phase") }?.locks ?: true

    private fun write(entries: List<JSONObject>): String {
        val array = JSONArray()
        entries.forEach { array.put(it) }
        return JSONObject().put("version", VERSION).put("records", array).toString()
    }

    /** An unreadable file counts as empty: diagnostics must never block startup. */
    private fun entries(text: String?): List<JSONObject> {
        if (text == null) return emptyList()
        return try {
            val array = JSONObject(text).getJSONArray("records")
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun encode(r: FailureRecord): JSONObject = JSONObject()
        .put("ownerType", r.ownerType.name)
        .put("ownerId", r.ownerId)
        .put("phase", r.phase.name)
        .put("errorClass", r.errorClass)
        .put("message", r.message ?: JSONObject.NULL)
        .put("stackTrace", r.stackTrace)
        .put("timestamp", r.timestamp)
        .put("hostVersion", r.hostVersion)
        .put("hostIdentity", r.hostIdentity)
        .put("loader", r.loader.name)
        .put("moduleBuild", r.moduleBuild)
        .put("process", r.process)

    private fun decode(o: JSONObject): FailureRecord? = try {
        FailureRecord(
            ownerType = OwnerType.valueOf(o.getString("ownerType")),
            ownerId = o.getString("ownerId"),
            phase = FailurePhase.valueOf(o.getString("phase")),
            errorClass = o.getString("errorClass"),
            message = if (o.isNull("message")) null else o.getString("message"),
            stackTrace = o.getString("stackTrace"),
            timestamp = o.getLong("timestamp"),
            hostVersion = o.getString("hostVersion"),
            hostIdentity = o.getString("hostIdentity"),
            loader = LoaderKind.valueOf(o.getString("loader")),
            moduleBuild = o.getString("moduleBuild"),
            process = o.getString("process"),
        )
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        const val LIMIT = 200
        private const val VERSION = 1
    }
}
