package me.dartcv.nuke.feature.common

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** At most [most] times within [withinMs], counted under [key]. */
internal class Limit(val key: String, val most: Int, val withinMs: Long) {
    companion object {
        const val HOUR_MS = 60 * MINUTE_MS
        const val DAY_MS = 24 * HOUR_MS
    }
}

/** When things were done lately, so that a feature does no more than a person would, also after a restart. After damage it does nothing for a day. Waits for files. */
internal class Quota(file: File, private val now: () -> Long = System::currentTimeMillis) {
    private val book = JsonBook(file) { JSONObject().put(CLOSED, now()) }

    /** Counts one more under the keys of all [limits], which is on disk when this returns; false when one of them is reached, and nothing counts. */
    @Synchronized
    fun take(vararg limits: Limit): Boolean {
        val now = now()
        val times = book.read()
        if (times.has(CLOSED) && times.getLong(CLOSED) > now - Limit.DAY_MS) return false
        if (limits.any { limit -> timesOf(times, limit.key).count { it > now - limit.withinMs } >= limit.most }) return false
        book.change { all ->
            all.remove(CLOSED)
            for (key in all.keys().asSequence().toList()) {
                val recent = timesOf(all, key).filter { it > now - Limit.DAY_MS }
                if (recent.isEmpty()) all.remove(key) else all.put(key, JSONArray(recent))
            }
            for (key in limits.map { it.key }.distinct()) all.put(key, JSONArray(timesOf(all, key) + now))
        }
        return true
    }

    private fun timesOf(all: JSONObject, key: String): List<Long> = all.optJSONArray(key)?.let { times -> List(times.length(), times::getLong) }.orEmpty()

    private companion object {
        /** No conversation has this id. */
        const val CLOSED = "*"
    }
}
