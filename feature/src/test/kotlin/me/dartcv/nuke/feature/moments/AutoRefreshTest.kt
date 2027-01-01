package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.MINUTE_MS
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoRefreshTest {
    @Test
    fun loadsPostsAboutAsOftenAsTheUserChose() {
        var now = 0L
        val scope = FakeScope().apply { answer = { _, _ -> CapResult.Ok(Unit) } }
        scope.values[AutoRefresh.every] = 10
        with(AutoRefresh) { scope.install { now } }
        fun pass(minutes: Int) = repeat(minutes) {
            now += MINUTE_MS
            scope.runPosted()
        }
        pass(9)
        assertEquals(0, scope.asked.size)
        pass(1)
        assertEquals(1, scope.asked.size)
        pass(9)
        assertEquals(1, scope.asked.size)
        pass(4)
        assertEquals(2, scope.asked.size)
    }
}
