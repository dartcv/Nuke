package me.dartcv.nuke.host.service

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RedPacketsTest {
    private val address = "wxpay://c2cbizmessagehandler/hongbao/receivehongbao"

    @Test fun anAddressNamesTheRedPacket() {
        val link = checkNotNull(RedPacketLink.of("$address?msgtype=1&channelid=2&sendid=10%2B1&ver=6"))
        assertEquals("10+1" to 2, link.id to link.channel)
        assertEquals(1, RedPacketLink.of("$address?sendid=7")?.channel)
    }

    @Test fun otherAddressesAreNone() {
        val others = listOf("", address, "$address?sendid=", "$address?xsendid=1", "weixin://openNativeUrl/weixinHB/startreceivebizhbrequest?sendid=1")
        assertEquals(emptyList<Any>(), others.mapNotNull(RedPacketLink::of))
    }

    @Test fun anAnswerTellsWhatIsLeft() {
        fun read(json: String) = RedPacketAnswer(JSONObject(json)).run { listOf(wasTaken, isForOthers, isEmpty, isExpired).indexOf(true) }
        assertEquals(listOf(0, 1, 2, 3, -1), listOf("""{"receiveStatus":2}""", """{"receiveStatus":1}""", """{"hbStatus":4}""", """{"hbStatus":5}""", "{}").map(::read))
    }

    @Test fun onlySomeEndsComeFromTheServer() {
        assertEquals(listOf(0, 4, 1000), (0..1000).filter(::isAnsweredByPay))
    }
}
