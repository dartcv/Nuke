package me.dartcv.nuke.feature.common

import org.json.JSONObject
import java.io.File

/**
 * The messages that a feature has dealt with, by their ids on the server, so that none is tried twice whatever happens.
 * After damage all up to that moment count as done. Waits for files.
 */
internal class MessageBook(file: File, private val now: () -> Long = System::currentTimeMillis) {
    private val book = JsonBook(file) { JSONObject().put(FLOOR, now()) }

    fun has(msgId: Long, sentAt: Long): Boolean = book.read().let { sentAt <= it.optLong(FLOOR) || it.has(msgId.toString()) }

    /** Notes the message sent at [sentAt]; it is on disk when this returns. False when it was there already. */
    @Synchronized
    fun add(msgId: Long, sentAt: Long): Boolean {
        if (has(msgId, sentAt)) return false
        book.change { entries ->
            entries.keys().asSequence().toList().filter { it != FLOOR && entries.optLong(it) < now() - KEPT_MS }.forEach(entries::remove)
            entries.put(msgId.toString(), sentAt)
        }
        return true
    }

    /** For what has certainly not happened. */
    @Synchronized
    fun forget(msgId: Long) = book.change { it.remove(msgId.toString()) }

    private companion object {
        const val FLOOR = "*"

        /** Longer than any red packet or transfer can be taken. */
        const val KEPT_MS = 4 * 24 * 60 * 60_000L
    }
}
