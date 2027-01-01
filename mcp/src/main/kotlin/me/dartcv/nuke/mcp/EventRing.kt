package me.dartcv.nuke.mcp

import org.json.JSONObject

/** The last events, in memory only, for clients that poll. Any thread. */
class EventRing(private val capacity: Int = 500, private val maxAgeMs: Long = 600_000, private val now: () -> Long) {
    class Event(internal val number: Long, val type: String, val time: Long, val payload: JSONObject, val account: String?)

    /** [cursor] asks for what comes after this page; [missed] tells that events were lost in between. */
    class Page(val events: List<Event>, val cursor: String, val missed: Boolean)

    private val run = java.lang.Long.toHexString(java.security.SecureRandom().nextLong())
    private val events = ArrayDeque<Event>()
    private var last = 0L

    private var isOpen = true

    /** [account] is the uid that it happened to. */
    @Synchronized
    fun add(type: String, payload: JSONObject, account: String?) {
        if (!isOpen) return
        dropOld()
        if (events.size == capacity) events.removeFirst()
        events += Event(++last, type, now(), payload, account)
    }

    /** Forgets everything and takes nothing until [open]. */
    @Synchronized
    fun close() {
        isOpen = false
        events.clear()
    }

    @Synchronized
    fun open() {
        isOpen = true
    }

    private fun dropOld() {
        while (events.isNotEmpty() && now() - events.first().time > maxAgeMs) events.removeFirst()
    }

    /** Up to [limit] events after [cursor] that [accept] lets through; from the oldest one without a cursor. */
    fun poll(cursor: String?, limit: Int, accept: (Event) -> Boolean): Page {
        val (waiting, newest) = synchronized(this) {
            dropOld()
            events.toList() to last
        }
        val known = cursor?.split('-')?.takeIf { it.size == 2 && it[0] == run }?.get(1)?.toLongOrNull()
        val after = known ?: 0
        val oldest = waiting.firstOrNull()?.number ?: (newest + 1)
        val missed = cursor != null && (known == null || oldest > after + 1)

        val page = ArrayList<Event>()
        var size = 0
        var position = after
        for (event in waiting) {
            if (event.number <= after) continue
            if (page.size == limit) break
            if (accept(event)) {
                val length = event.payload.toString().length
                if (page.isNotEmpty() && size + length > MAX_PAGE) break
                size += length
                page += event
            }
            position = event.number
        }
        if (waiting.isEmpty()) position = newest
        return Page(page, "$run-$position", missed)
    }

    private companion object {
        /** Characters; keeps a page well below the limit of an answer. */
        const val MAX_PAGE = 256 * 1024
    }
}
