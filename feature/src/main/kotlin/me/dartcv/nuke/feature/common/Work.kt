package me.dartcv.nuke.feature.common

import java.io.File
import java.time.Instant
import java.time.ZoneId
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.storage.AtomicFile
import org.json.JSONException
import org.json.JSONObject

internal const val MINUTE_MS = 60_000L

/** Runs [round] in the background again and again until the feature ends, never twice at once. It tells how many ms to wait. */
internal fun FeatureScope.repeatedly(firstMs: Long, round: () -> Long) {
    fun next(delayMs: Long) {
        // In short steps, so that a clock that was changed is noticed.
        post(delayMs.coerceIn(1_000, MINUTE_MS)) {
            background {
                var wait = MINUTE_MS
                try {
                    wait = round()
                } finally {
                    next(wait)
                }
            }
        }
    }
    next(firstMs)
}

/** The local day of [now], and the time on it at which something is to be done, in [minutes] since midnight as a TimeOption has them. */
internal class Today(val now: Long, minutes: Int, zone: ZoneId = ZoneId.systemDefault()) {
    private val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day: Long = date.toEpochDay()
    val at: Long = date.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
    val isReached: Boolean get() = now >= at
}

/** A small JSON object on disk. A damaged one is replaced by [repaired] once, so that it is never taken for an empty one. Waits for files. */
internal class JsonBook(file: File, private val repaired: () -> JSONObject) {
    private val file = AtomicFile(file)

    fun read(): JSONObject {
        val text = file.read() ?: return JSONObject()
        return parse(text) ?: JSONObject(file.update { from(it).toString() })
    }

    /** Returns once the change is on disk. */
    fun change(action: (JSONObject) -> Unit) {
        file.update { from(it).also(action).toString() }
    }

    private fun from(text: String?): JSONObject = if (text == null) JSONObject() else parse(text) ?: repaired()

    private fun parse(text: String): JSONObject? = try {
        JSONObject(text)
    } catch (_: JSONException) {
        null
    }
}

/** The last day on which something was done, by a key. After damage all count as done today. */
internal class DayBook(file: File, today: () -> Long) {
    private val book = JsonBook(file) { JSONObject().put(FLOOR, today()) }

    fun isDone(key: String, day: Long): Boolean = book.read().let { maxOf(it.optLong(FLOOR), it.optLong(key)) } >= day

    /** Forgets the days before [day]. */
    fun mark(key: String, day: Long) = book.change { days ->
        days.keys().asSequence().toList().filter { days.optLong(it) < day }.forEach(days::remove)
        days.put(key, day)
    }

    fun forget(key: String) = book.change { it.remove(key) }

    private companion object {
        const val FLOOR = "*"
    }
}

/** Whether what was asked for may have happened all the same. */
internal val CapError.isUncertain: Boolean get() = code == ErrorCode.TIMEOUT || code == ErrorCode.INTERNAL

/** Whether nothing happened and it may work later. */
internal val CapError.isTooEarly: Boolean get() = code == ErrorCode.NOT_READY || code == ErrorCode.UNAVAILABLE || code == ErrorCode.RATE_LIMITED
