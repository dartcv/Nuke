package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.feature.FakeScope
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RedPacketDetailsTest {
    /** Installs strings that show their arguments. */
    @Before fun strings() = Unit.also { FakeScope() }

    private fun title(json: String): List<String> = JSONObject(json).also(RedPacketDetails::addRest).optString("headTitle").split("\n")

    @Test fun tellsWhatIsLeftAsFarAsItIsKnown() {
        val all = title("""{"headTitle":"5 packets","totalNum":5,"recNum":3,"totalAmount":1000,"recAmount":607}""")
        assertEquals("5 packets", all[0])
        assertEquals(true, "3, 5" in all[1] && "6.07, 10.00, 3.93" in all[1])
        assertEquals(1, title("""{"totalNum":5,"recNum":3}""").size)
        assertEquals(listOf("one"), title("""{"headTitle":"one","totalNum":1,"recNum":1,"totalAmount":5}"""))
    }
}
