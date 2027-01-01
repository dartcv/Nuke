package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FabricateHistoryTest {
    @Test fun historyXmlHasRowsAndEscapes() {
        val xml = forgedHistoryXml(
            "Title", "Desc",
            listOf(ForgedMessage("wxid_a", "Alice", "https://example.test/a.jpg", "hi <b>&", 1_700_000_000_000L)),
        )
        assertTrue(xml.contains("<title>Title</title>"))
        assertTrue(xml.contains("<des>Desc</des>"))
        assertTrue(xml.contains("count=\"1\""))
        assertTrue(xml.contains("<sourcename>Alice</sourcename>"))
        assertTrue(xml.contains("hi &lt;b&gt;&amp;"))
        assertTrue(xml.contains("<srcMsgCreateTime>1700000000</srcMsgCreateTime>"))
    }

    @Test fun protobufFieldRoundTrip() {
        val bytes = protobufFieldString(2, "wxid_x") + protobufFieldString(4, "123@chatroom")
        val fields = protobufStrings(bytes)
        assertEquals("wxid_x", fields[2])
        assertEquals("123@chatroom", fields[4])
    }

    @Test fun malformedProtobufDoesNotThrow() {
        val fields = protobufStrings(byteArrayOf(0x12, 0x7f, 0x01))
        assertTrue(fields.isEmpty())
    }

    @Test fun surnamesAreNotShort() {
        assertTrue(COMMON_SURNAMES.size >= 100)
        assertEquals("\u738b", COMMON_SURNAMES.first())
        assertNotNull(protobufFieldString(1, ""))
    }
}
