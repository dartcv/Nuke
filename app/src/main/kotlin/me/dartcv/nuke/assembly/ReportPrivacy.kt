package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.OwnerType

/**
 * Makes failure records and the log fit for a report that users share (docs/11 section 6): long numbers and WeChat's ids of people
 * and groups keep their first and last two characters, file paths are left out, and exception messages, which may quote a chat, are kept
 * only in the records of the module's own system parts. An id that somebody chose cannot be told from a word, so nothing may log one.
 */
internal object ReportPrivacy {
    private val NUMBER = Regex("\\d{5,}")
    private val PERSON = Regex("""(?<=\b(?:wxid|gh)_)[\w-]{5,}""")
    private val ADDRESS = Regex("""[\w-]{5,}(?=@(?:im\.)?(?:chatroom|openim|stranger)\b)""")
    private val PATH = Regex("""(?<![\w/])(/[\w.@~=+$-]+){2,}""")
    private val FRAME = Regex("""^\s*(at |\.\.\. \d+ )""")
    private val CAUSE = Regex("""^\s*(Caused by: |Suppressed: )[\w.$]+""")

    // Causes can form a loop.
    private const val MAX_CAUSES = 5
    private const val MAX_FRAMES = 40

    fun clean(record: FailureRecord): FailureRecord {
        val system = record.ownerType == OwnerType.SYSTEM
        val stack = if (system) record.stackTrace else withoutMessages(record)
        return record.copy(message = if (system) record.message?.let(::mask) else null, stackTrace = mask(stack))
    }

    /** The stack trace of [error] and of what caused it, without their messages. */
    fun trace(error: Throwable): String = generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString("\nCaused by: ") { e ->
        (listOf(e.javaClass.name) + e.stackTrace.take(MAX_FRAMES).map { "\tat $it" }).joinToString("\n")
    }

    private fun withoutMessages(record: FailureRecord): String =
        (listOf(record.errorClass) + record.stackTrace.lines().drop(1).mapNotNull { line ->
            if (FRAME.containsMatchIn(line)) line else CAUSE.find(line)?.value
        }).joinToString("\n")

    fun mask(text: String): String = listOf(PERSON, ADDRESS, NUMBER).fold(PATH.replace(text, "<path>")) { rest, id ->
        id.replace(rest) { m -> m.value.take(2) + "*".repeat(m.value.length - 4) + m.value.takeLast(2) }
    }
}
