package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadReceiptsTest {
    @Test fun endpointKeepsOnlyPlainHttpBase() {
        assertEquals("https://rr.example/base", normalizeEndpoint("https://rr.example/base/"))
        assertNull(normalizeEndpoint("ftp://rr.example"))
        assertNull(normalizeEndpoint("https://user:pass@rr.example"))
        assertNull(normalizeEndpoint("https://rr.example/?x=1"))
        assertNull(normalizeEndpoint(""))
        assertNull(normalizeEndpoint("https://rr.example/a b"))
    }

    @Test fun idIsStableAndHex() {
        val first = receiptId("wxid_a", "hello", 1700000000000L)
        assertEquals(first, receiptId("wxid_a", "hello", 1700000000000L))
        assertEquals(64, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertTrue(first != receiptId("wxid_a", "hello", 1700000000001L))
    }
}
