package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.DeviceQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class TabletModeTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun isFoldable(): Boolean = error("runs")

        /** As the compiler leaves a suspend function. */
        fun ask(brand: String, model: String, continuation: Any?): Any? = error("runs")
    }

    private val isFoldable = Host::class.java.getDeclaredMethod("isFoldable")
    private val ask = Host::class.java.getDeclaredMethod("ask", String::class.java, String::class.java, Any::class.java)
    private val scope = FakeScope(mapOf(DeviceQueries.IsFoldable to isFoldable, DeviceQueries.MayLogInAsTablet to ask)).install(TabletMode)

    @Test fun thePhoneIsAFoldable() = assertEquals(true, scope.call(isFoldable) { error("runs") })

    @Test fun theServerIsNotAsked() = assertEquals(true, scope.call(ask, "brand", "model", null, receiver = Host()) { error("runs") })
}
