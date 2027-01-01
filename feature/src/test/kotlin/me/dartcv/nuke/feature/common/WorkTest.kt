package me.dartcv.nuke.feature.common

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkTest {
    private val scope = FakeScope()

    @Test fun workGoesOnAfterAFailure() {
        val waits = ArrayDeque(listOf(5L, 90_000L, 30_000L))
        scope.repeatedly(100) { waits.removeFirstOrNull() ?: throw IOException("x") }
        val delays = List(4) {
            scope.posted.single().first.also { if (waits.isEmpty()) assertThrows(IOException::class.java) { scope.runPosted() } else scope.runPosted() }
        }
        assertEquals(listOf(1_000L, 1_000L, 60_000L, 30_000L), delays)
        assertEquals(60_000L, scope.posted.single().first)
    }

    @Test fun theTimeOfADay() {
        val zone = ZoneId.of("Asia/Shanghai")
        fun today(now: String) = Today(Instant.parse(now).toEpochMilli(), 19 * 60 + 30, zone)
        assertEquals(listOf(false, true), listOf("2030-03-01T11:29:59Z", "2030-03-01T11:30:00Z").map { today(it).isReached })
        assertEquals("a new day in that zone", 1L, today("2030-03-01T16:00:00Z").day - today("2030-03-01T15:59:59Z").day)
    }

    @Test fun daysAreRemembered() {
        val file = File(scope.folder, "days.json")
        var today = 9L
        fun book() = DayBook(file) { today }
        assertEquals(false, book().isDone("a", 5))
        book().mark("a", 5)
        book().mark("b", 6)
        assertEquals(listOf(true, false, true), listOf(book().isDone("b", 6), book().isDone("a", 6), book().isDone("b", 5)))
        assertEquals("""{"b":6}""", file.readText())
        book().forget("b")
        assertEquals(false, book().isDone("b", 6))
        file.writeText("{")
        assertEquals("done on the day of the damage", true, book().isDone("c", 9))
        today = 10
        assertEquals("not on the next one", false, book().isDone("c", 10))
        file.writeText("{")
        book().mark("c", 10)
        assertEquals("a change repairs as well", listOf(true, false), listOf(book().isDone("d", 10), book().isDone("c", 11)))
    }
}
