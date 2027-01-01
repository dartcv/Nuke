package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.feature.common.JsonBook
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

/** How often something is to happen; [after] gives the next time by the clock on the wall. */
internal enum class Repeat(val after: (LocalDateTime) -> LocalDateTime?) {
    ONCE({ null }),
    DAILY({ it.plusDays(1) }),
    WORKDAYS({ at -> generateSequence(at.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek < DayOfWeek.SATURDAY } }),
    WEEKLY({ it.plusWeeks(1) }),
}

/** Something to send at [at]: to [peer], or to Moments when it is empty. [account] has planned it, and only that one sends it. */
internal data class Planned(val id: Long, val account: String, val peer: String, val text: String, val at: LocalDateTime, val repeat: Repeat)

/** What is still to be sent, on disk. Each change is there when its call returns. After damage it is empty: better nothing than something twice. */
internal class Plan(file: File) {
    private val book = JsonBook(file, ::JSONObject)

    /** By time. */
    fun all(): List<Planned> = listOf(book.read()).sortedBy { it.at }

    fun add(account: String, peer: String, text: String, at: LocalDateTime, repeat: Repeat) = change { all ->
        all + Planned((all.maxOfOrNull { it.id } ?: 0) + 1, account, peer, text, at, repeat)
    }

    fun remove(id: Long) = change { all -> all.filter { it.id != id } }

    /** Takes what is due off the plan, or moves it to its next time after [now], before it is done. False when it is not there any more. */
    fun take(planned: Planned, now: LocalDateTime): Boolean {
        var taken = false
        change { all ->
            taken = planned in all
            all.mapNotNull { if (it == planned) next(it, now) else it }
        }
        return taken
    }

    private fun next(planned: Planned, now: LocalDateTime): Planned? =
        generateSequence(planned.repeat.after(planned.at), planned.repeat.after).firstOrNull { it > now }?.let { planned.copy(at = it) }

    private fun change(action: (List<Planned>) -> List<Planned>) = book.change { json -> json.put(ENTRIES, JSONArray(action(listOf(json)).map(::toJson))) }

    private fun listOf(json: JSONObject): List<Planned> = json.optJSONArray(ENTRIES)?.let { entries ->
        List(entries.length()) { i ->
            entries.getJSONObject(i).run {
                Planned(getLong("id"), getString("account"), getString("peer"), getString("text"), LocalDateTime.parse(getString("at")), Repeat.valueOf(getString("repeat")))
            }
        }
    }.orEmpty()

    private fun toJson(it: Planned) = JSONObject().put("id", it.id).put("account", it.account).put("peer", it.peer).put("text", it.text)
        .put("at", it.at.toString()).put("repeat", it.repeat.name)

    companion object {
        private const val ENTRIES = "entries"
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")

        /** "2027-01-31 08:30", or only "08:30" for the next time that the clock shows it; null for what is no time still to come. */
        fun parseTime(typed: String, now: LocalDateTime): LocalDateTime? {
            val text = typed.trim().replace('\uff1a', ':')
            val at = try {
                if (' ' in text) {
                    LocalDateTime.parse(text.replace(Regex("\\s+"), " "), DateTimeFormatter.ofPattern("uuuu-M-d H:mm").withResolverStyle(ResolverStyle.STRICT))
                } else {
                    LocalTime.parse(text, DateTimeFormatter.ofPattern("H:mm")).let { time -> now.truncatedTo(ChronoUnit.DAYS).with(time).let { if (it > now) it else it.plusDays(1) } }
                }
            } catch (_: DateTimeException) {
                return null
            }
            return at.takeIf { it > now }
        }
    }
}
