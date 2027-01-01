package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.log.LogLevel
import me.dartcv.nuke.runtime.log.LogSink
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Keeps the latest lines of the module's log for the diagnostics report and hands all of them to [next]. Any thread.
 * VERBOSE and DEBUG are not kept: release builds have none.
 */
internal class LogHistory(private val next: LogSink, private val capacity: Int = 500, private val time: () -> Long = System::currentTimeMillis) : LogSink {
    private class Line(val time: Long, val level: LogLevel, val text: String)

    private val lines = ArrayDeque<Line>()

    override fun write(level: LogLevel, message: String, error: Throwable?) {
        if (level >= LogLevel.INFO) {
            // Text only: an exception may hold on to an Activity.
            val line = Line(time(), level, ReportPrivacy.mask(listOfNotNull(message, error?.let(ReportPrivacy::trace)).joinToString("\n")))
            synchronized(lines) {
                if (lines.size == capacity) lines.removeFirst()
                lines += line
            }
        }
        next.write(level, message, error)
    }

    /** Oldest first. */
    fun text(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
        return synchronized(lines) { lines.toList() }.joinToString("\n") { "${format.format(it.time)} ${it.level.name.first()} ${it.text}" }
    }
}
