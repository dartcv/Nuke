package me.dartcv.nuke.feature.look

import android.util.DisplayMetrics
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.LookQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@Suppress("DEPRECATION")
class CustomDpiTest {
    @Suppress("unused")
    private class Host {
        fun metrics(): DisplayMetrics = error("runs")
    }

    private val target = Host::class.java.getDeclaredMethod("metrics")
    private val scope = FakeScope(mapOf(LookQueries.ScreenMetrics to target)).install(CustomDpi)
    private val shared = DisplayMetrics().apply {
        densityDpi = 480
        density = 3f
        scaledDensity = 4.5f
    }

    private fun metrics() = scope.call(target, receiver = Host()) { shared } as DisplayMetrics

    @Test fun withoutANumberNothingChanges() = assertSame(shared, metrics())

    @Test fun theTextsKeepTheirPart() {
        scope.change(CustomDpi.dpi, 320)
        assertEquals(listOf(320, 2f, 3f), metrics().let { listOf(it.densityDpi, it.density, it.scaledDensity) })
        assertEquals("the system's own stay", listOf(480, 3f), listOf(shared.densityDpi, shared.density))
    }

    @Test fun nobodyLocksThemselvesOut() {
        scope.change(CustomDpi.dpi, 1)
        assertEquals(170, metrics().densityDpi)
    }
}
