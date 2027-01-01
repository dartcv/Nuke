package me.dartcv.nuke.feature.other

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeveloperToolsTest {
    @Test fun parsesHexWithSpaces() {
        assertArrayEquals(byteArrayOf(0x0a, 0x7f.toByte()), parseHex("0a 7f"))
        assertArrayEquals(ByteArray(0), parseHex(" "))
        assertNull(parseHex("0"))
        assertNull(parseHex("zz"))
    }

    @Test fun clearsOnlyTheFridaBitOfField128() {
        val input = byteArrayOf(0x80.toByte(), 0x08, 0x02, 0x12, 0x01, 0x41)
        val cleared = clearFridaFlag(input)
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x08, 0x00, 0x12, 0x01, 0x41), cleared)
        org.junit.Assert.assertSame(cleared, clearFridaFlag(cleared))
    }

    @Test fun leavesOtherBitsAndOtherFields() {
        val input = byteArrayOf(0x80.toByte(), 0x08, 0x13, 0x12, 0x01, 0x02)
        val cleared = clearFridaFlag(input)
        assertEquals(0x11, cleared[2].toInt() and 0xff)
        assertEquals(input[3].toInt(), cleared[3].toInt())
    }
}
