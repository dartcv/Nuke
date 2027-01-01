package me.dartcv.nuke.feature.message

import me.dartcv.nuke.host.storage.AtomicFile
import java.io.File

/** The messages that were recalled and kept, by their ids on the server, in a file with one id on each line. Forgets the oldest. */
internal class RecalledMessages(file: File, private val limit: Int = 5000) {
    private val file = AtomicFile(file)

    @Volatile
    private var known: Set<Long> = emptySet()

    /** Any thread; false for all until [load] has read the file. */
    operator fun contains(serverId: Long): Boolean = serverId in known

    @Synchronized
    fun load() {
        known = parse(file.read())
    }

    /** Waits for the disk; false when the message was there already. */
    @Synchronized
    fun add(serverId: Long): Boolean {
        var isNew = false
        file.update { text ->
            val before = parse(text)
            isNew = serverId !in before
            known = LinkedHashSet((before + serverId).toList().takeLast(limit))
            known.joinToString("\n")
        }
        return isNew
    }

    private fun parse(text: String?): Set<Long> = text.orEmpty().lineSequence().mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }
}
