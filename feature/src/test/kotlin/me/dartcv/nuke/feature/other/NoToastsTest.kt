package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class NoToastsTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun recover(): Any? = null
        fun offer(record: Any?, config: Any?): Boolean = true
    }

    private val recover = Host::class.java.getDeclaredMethod("recover")
    private val offer = Host::class.java.getDeclaredMethod("offer", Any::class.java, Any::class.java)
    private val scope = FakeScope(mapOf(SystemQueries.ShowRecovery to recover, SystemQueries.OfferScreenshot to offer)).install(NoToasts)

    private fun shown() = listOf(scope.call(recover) { "shown" }, scope.call(offer, null, null) { true })

    @Test fun eachPromptCanStay() {
        assertEquals(listOf(null, false), shown())
        scope.change(NoToasts.offers, setOf(NoToasts.Offer.SCREENSHOT))
        assertEquals(listOf("shown", false), shown())
        scope.change(NoToasts.offers, setOf(NoToasts.Offer.WATCHING))
        assertEquals(listOf(null, true), shown())
    }
}
