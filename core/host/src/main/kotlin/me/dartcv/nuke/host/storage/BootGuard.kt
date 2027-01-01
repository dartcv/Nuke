package me.dartcv.nuke.host.storage

import org.json.JSONException
import org.json.JSONObject

data class BootState(val unfinished: Int = 0, val lastStart: Long = 0, val safeMode: Boolean = false)

data class BootDecision(val safeMode: Boolean, val enteredNow: Boolean, val crashedStarts: Int)

/**
 * boot.json (docs/11 section 4): counts starts that did not reach first frame plus 15 seconds. After [CRASH_LIMIT]
 * such starts in a row, safe mode switches on and stays on until it is switched off by hand.
 */
class BootGuard(private val file: AtomicFile, private val clock: () -> Long = System::currentTimeMillis) {
    /** Main process only. */
    fun begin(): BootDecision {
        var decision = BootDecision(safeMode = false, enteredNow = false, crashedStarts = 0)
        file.update { text ->
            val state = decode(text)
            val enteredNow = !state.safeMode && state.unfinished >= CRASH_LIMIT
            val safeMode = state.safeMode || enteredNow
            decision = BootDecision(safeMode, enteredNow, state.unfinished)
            encode(BootState(state.unfinished + 1, clock(), safeMode))
        }
        return decision
    }

    fun finish() {
        file.update { text -> encode(decode(text).copy(unfinished = 0)) }
    }

    fun peek(): BootState = decode(file.read())

    fun setSafeMode(on: Boolean) {
        file.update { text ->
            val state = decode(text)
            encode(if (on) state.copy(safeMode = true) else state.copy(safeMode = false, unfinished = 0))
        }
    }

    private fun encode(state: BootState): String = JSONObject()
        .put("version", VERSION)
        .put("unfinished", state.unfinished)
        .put("lastStart", state.lastStart)
        .put("safeMode", state.safeMode)
        .toString()

    /** Missing or unreadable markers count as a fresh state. */
    private fun decode(text: String?): BootState {
        if (text == null) return BootState()
        return try {
            val o = JSONObject(text)
            BootState(o.optInt("unfinished", 0), o.optLong("lastStart", 0), o.optBoolean("safeMode", false))
        } catch (_: JSONException) {
            BootState()
        }
    }

    companion object {
        const val CRASH_LIMIT = 3
        const val CLEAR_DELAY_MS = 15_000L
        private const val VERSION = 1
    }
}
