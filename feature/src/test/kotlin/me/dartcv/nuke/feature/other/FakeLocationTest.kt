package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs

class FakeLocationTest {
    interface Place {
        fun getLatitude(): Double
        fun getLongitude(): Double
        fun getCoordinateType(): Int
        fun getAccuracy(): Float
        fun getAddress(): String?
        fun getIndoorLocationType(): Int
    }

    private class Real(private val type: Int) : Place {
        override fun getLatitude() = 10.0
        override fun getLongitude() = 20.0
        override fun getCoordinateType() = type
        override fun getAccuracy() = 35f
        override fun getAddress() = "home"
        override fun getIndoorLocationType() = 2
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun onLocationChanged(place: Place?, error: Int, reason: String) = Unit
    }

    private val received = Host::class.java.getDeclaredMethod("onLocationChanged", Place::class.java, Int::class.javaPrimitiveType, String::class.java)
    private val scope = FakeScope(
        mapOf(
            SystemQueries.Location to Place::class.java,
            SystemQueries.LocationReceived to listOf(received),
            SystemQueries.ToChineseMap to FakeLocationTest::class.java.getDeclaredMethod("shift", DoubleArray::class.java, DoubleArray::class.java),
        ),
    ).apply {
        values[FakeLocation.place] = "31.5, 121.25"
        values[FakeLocation.spread] = 0
        install(FakeLocation)
    }

    /** What WeChat hears; null when nothing. */
    private fun heard(real: Place?): Place? {
        var heard: Place? = null
        scope.call(received, real, 0, "OK", receiver = Host()) { heard = it[0] as Place?; null }
        return heard
    }

    @Test fun onlyTheChosenPlaceIsHeardOf() {
        val place = heard(Real(type = 1))!!
        assertEquals(listOf(31.5, 121.25), listOf(place.getLatitude(), place.getLongitude()))
        assertEquals("as exact as the real one", 35f, place.getAccuracy())
        assertEquals("no address, no building", listOf(null, 0), listOf(place.getAddress(), place.getIndoorLocationType()))
        assertNull(heard(null))
    }

    @Test fun coordinatesAreOfTheKindThatWasAskedFor() {
        val place = heard(Real(type = 0))!!
        assertEquals(31.4, place.getLatitude(), 1e-9)
        assertEquals(121.05, place.getLongitude(), 1e-9)
    }

    @Test fun withoutAValidPlaceNothingIsHeard() {
        scope.change(FakeLocation.place, "somewhere")
        assertNull(heard(Real(type = 1)))
        assertNull(heard(Real(type = 1)))
        assertEquals("told once", 1, scope.toasts.size)
        scope.change(FakeLocation.place, "1, 2")
        assertEquals(1.0, heard(Real(type = 1))!!.getLatitude(), 0.0)
    }

    @Test fun coordinatesAreReadAsMapsGiveThem() {
        fun read(text: String) = FakeLocation.parse(text)?.let { it.latitude to it.longitude }
        assertEquals(39.9 to 116.4, read("39.9,116.4"))
        assertEquals(39.9 to 116.4, read(" 39.9， 116.4 "))
        assertEquals("the other way round", 39.9 to 116.4, read("116.4 39.9"))
        assertEquals(-33.8 to 151.2, read("-33.8;151.2"))
        assertEquals(listOf(null, null, null, null), listOf(read(""), read("39.9"), read("1,2,3"), read("200, 100")))
    }

    @Test fun thePlaceMovesWithinTheSpread() {
        val center = FakeLocation.Point(60.0, 30.0)
        val north = FakeLocation.around(center, 1000, turn = 0.25, distance = 1.0)
        assertEquals(60.0 + 1000 / 111_320.0, north.latitude, 1e-9)
        val east = FakeLocation.around(center, 1000, turn = 0.0, distance = 1.0)
        assertEquals("degrees are half as long here", 30.0 + 2 * 1000 / 111_320.0, east.longitude, 1e-9)
        assertEquals(0.0, abs(FakeLocation.around(center, 1000, 0.3, 0.0).latitude - 60.0), 0.0)
        assertNotEquals(north.latitude, FakeLocation.around(center, 1000, 0.3, 0.5).latitude)
    }

    private companion object {
        @JvmStatic fun shift(from: DoubleArray, to: DoubleArray): Boolean {
            to[0] = from[0] + 0.1
            to[1] = from[1] + 0.2
            return true
        }
    }
}
