package me.dartcv.nuke.feature.common

import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class QuotaTest {
    private var now = 1_000_000_000L
    private val file = File(FakeScope().folder, "quota.json")
    private fun take(chat: String) = Quota(file) { now }.take(Limit("all", 3, Limit.HOUR_MS), Limit("all", 4, Limit.DAY_MS), Limit(chat, 2, Limit.HOUR_MS))

    @Test fun nothingBeyondALimit() {
        assertEquals(listOf(true, true, false), List(3) { take("a") })
        assertEquals("what was refused does not count", listOf(true, false), List(2) { take("b") })
        now += Limit.HOUR_MS
        assertEquals("one more on that day", listOf(true, false), List(2) { take("a") })
        now += Limit.DAY_MS
        assertEquals(true, take("a"))
    }

    @Test fun closedForADayAfterDamage() {
        take("a")
        file.writeText("[")
        assertEquals(false, take("b"))
        now += Limit.DAY_MS
        assertEquals(true, take("b"))
    }
}
