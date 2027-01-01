package me.dartcv.nuke.host.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoredMessageTest {
    @Suppress("PropertyName", "unused") // WeChat's names, read by reflection.
    private class Row(val field_talker: String, val field_content: String, val field_isSend: Int = 0, val field_type: Int = 1)

    @Test fun inAGroupTheContentStartsWithItsSender() {
        val message = StoredMessage(Row("1@chatroom", "wxid_a:\nhello: you"))
        assertEquals(listOf("wxid_a", "hello: you"), listOf(message.sender, message.body))
        val picture = StoredMessage(Row("1@chatroom", "wxid_a:<msg/>"))
        assertEquals(listOf("wxid_a", "<msg/>"), listOf(picture.sender, picture.body))
    }

    @Test fun otherMessagesHaveNoSenderInThem() {
        for (message in listOf(Row("1@chatroom", "a:\nb", field_isSend = 1), Row("wxid_a", "a:\nb")).map(::StoredMessage)) {
            assertNull(message.sender)
            assertEquals("a:\nb", message.body)
        }
    }

    @Test fun kindsOfAppMessagesAreAppMessages() {
        assertEquals(listOf(true, true, true, false), listOf(StoredMessage.APP, StoredMessage.FILE, StoredMessage.QUOTE, StoredMessage.TEXT).map { StoredMessage(Row("", "", 0, it)).isApp })
    }

    @Test fun moneyAndVoicesAreNotForwarded() {
        fun forwarded(vararg types: Int) = types.filter { StoredMessage(Row("", "", 0, it)).canBeForwarded }
        assertEquals(listOf(1, 3, 49, StoredMessage.FILE), forwarded(1, 3, 34, 49, 50, StoredMessage.FILE, StoredMessage.NOTE, 419430449, 436207665))
    }
}
