package me.dartcv.nuke.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventRingTest {
    private var now = 0L
    private val ring = EventRing(3, 1_000) { now }
    private fun add(n: Int, type: String = "a.x") = ring.add(type, JSONObject().put("n", n), "5")
    private fun EventRing.Page.numbers() = events.map { it.payload.getInt("n") }
    private fun poll(cursor: String? = null, limit: Int = 100, accept: (EventRing.Event) -> Boolean = { true }) = ring.poll(cursor, limit, accept)

    @Test fun pagesFollowEachOther() {
        for (i in 1..3) add(i)
        val first = poll(limit = 2)
        assertEquals(listOf(1, 2), first.numbers())
        val second = poll(first.cursor)
        assertEquals(listOf(3), second.numbers())
        assertEquals(emptyList<Int>(), poll(second.cursor).numbers())
        add(4)
        assertEquals(listOf(4), poll(second.cursor).numbers())
        assertFalse(first.missed || second.missed)
    }

    @Test fun lostEventsAreAdmitted() {
        add(1)
        val cursor = poll().cursor
        for (i in 2..5) add(i)
        val page = poll(cursor)
        assertEquals(listOf(3, 4, 5), page.numbers())
        assertTrue(page.missed)
        assertFalse(poll(page.cursor).missed)
    }

    @Test fun oldEventsGo() {
        add(1)
        now = 500
        add(2)
        now = 1_001
        assertEquals(listOf(2), poll().numbers())
    }

    @Test fun oldEventsGoWithoutAPoll() {
        add(1)
        now = 5_000
        add(2)
        now = 0 // a poll would drop nothing now
        assertEquals(listOf(2), poll().numbers())
    }

    @Test fun aClosedRingKeepsNothing() {
        add(1)
        ring.close()
        add(2)
        ring.open()
        add(3)
        assertEquals(listOf(3), poll().numbers())
    }

    @Test fun skippedEventsAreNotScannedAgain() {
        add(1, "b.y")
        add(2, "b.y")
        var seen = 0
        val page = poll { seen++; it.type == "a.x" }
        assertEquals(emptyList<Int>(), page.numbers())
        poll(page.cursor) { seen++; true }
        assertEquals(2, seen)
    }

    @Test fun cursorsOfAnotherRunStartOver() {
        add(1)
        val old = EventRing(3, 1_000) { now }.poll(null, 1) { true }.cursor
        for (cursor in listOf(old, "x", "", "1-2-3")) {
            assertEquals(cursor, listOf(1), poll(cursor).numbers())
            assertTrue(poll(cursor).missed)
        }
    }

    @Test fun pagesStaySmall() {
        for (i in 1..3) ring.add("a.x", JSONObject().put("n", i).put("t", "x".repeat(300_000)), "5")
        val page = poll()
        assertEquals(listOf(1), page.numbers())
        assertEquals(listOf(2), poll(page.cursor).numbers())
    }
}
