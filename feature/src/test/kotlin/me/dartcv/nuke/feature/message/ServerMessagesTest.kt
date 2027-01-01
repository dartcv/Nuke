package me.dartcv.nuke.feature.message

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Test

/** The features that change what the server sent before WeChat sees it. */
class ServerMessagesTest {
    class Text { @JvmField var text: String? = null }

    /** Reads itself as WeChat's message of the server does; only the numbers that the module asks for. */
    class Received {
        @JvmField var from: Text? = null
        @JvmField var type = 0
        @JvmField var content: Text? = null
        @JvmField var source: String? = null

        @Suppress("unused")
        fun parseFrom(bytes: ByteArray): Received = apply {
            when (bytes.firstOrNull()?.toInt()?.and(0xFF)) {
                0x12 -> from = Text()
                0x20 -> type = bytes[1].toInt()
                0x2A -> content = Text()
                0x52 -> source = ""
            }
        }
    }
    class Parcel(@JvmField val message: Received)
    object Server {
        @JvmStatic fun receive(parcel: Any): String = "stored $parcel"
        @JvmStatic fun push(id: Long, message: Any) = "told $id $message"
    }

    private val receive = Server::class.java.getMethod("receive", Any::class.java)
    private val push = Server::class.java.getMethod("push", Long::class.java, Any::class.java)
    private val scope = FakeScope(
        mapOf(MessageQueries.Receive to receive, MessageQueries.Received to Parcel::class.java.getField("message"), MessageQueries.LightPush to push),
    )

    private fun message(from: String, content: String? = null, type: Int = 1, source: String? = null) = Received().also {
        it.from = Text().apply { text = from }
        it.content = content?.let { Text().apply { text = it } }
        it.type = type
        it.source = source
    }

    private fun sourceOf(from: String, source: String?) = message(from, source = source).also { scope.call(receive, Parcel(it)) }.source

    @Test fun callsToEverybodyAreNoCalls() {
        scope.install(NoAtAllAlert)
        val all = "<msgsource><atuserlist><![CDATA[notify@all]]></atuserlist></msgsource>"
        val calm = "<msgsource><atuserlist><![CDATA[]]></atuserlist></msgsource>"
        assertEquals(calm, sourceOf("1@chatroom", all))
        assertEquals("another mention stays", "<atuserlist>,wxid_me</atuserlist>", sourceOf("1@chatroom", "<atuserlist>notify@all,wxid_me</atuserlist>"))
        assertEquals(null, sourceOf("1@chatroom", null))
        assertEquals(calm, message("1@chatroom", source = all).also { scope.call(push, 1L, it) }.source)
        scope.values[NoAtAllAlert.except] = listOf("1@chatroom")
        assertEquals(all, sourceOf("1@chatroom", all))
        assertEquals(calm, sourceOf("2@chatroom", all))
        scope.values[NoAtAllAlert.only] = listOf("3@chatroom")
        assertEquals(all, sourceOf("2@chatroom", all))
    }

    private fun clean(xml: String) = NoReadTracking.withoutForeignPictures(xml)

    @Test fun picturesOnForeignServersAreGone() {
        assertEquals("<a><thumburl></thumburl></a>", clean("<a><thumburl>http://evil.example/pixel?id=1</thumburl></a>"))
        assertEquals("<thumbUrl></thumbUrl>", clean("<thumbUrl><![CDATA[https://evil.example/pixel]]></thumbUrl>"))
        assertEquals("<emoji cdnurl=\"\" md5=\"1\"/>", clean("<emoji cdnurl=\"http://evil.example/a\" md5=\"1\"/>"))
        for (address in listOf(
            "//evil.example/a", "http://qq.com.evil.example/", "http://qq.com@evil.example/", "http://evilqq.com/a", "HTTP://EVIL.example", "http://evil.example/#http://qq.com/",
            "&#104;ttp://evil.example", "http<!-- -->://evil.example", "<![CDATA[http:]]><![CDATA[//evil.example]]>", " http://evil.example/ ", "http://127.0.0.1/",
        )) assertEquals(address, "<avatar></avatar>", clean("<avatar>$address</avatar>"))
    }

    @Test fun everythingElseStays() {
        for (xml in listOf(
            "<thumburl>https://mmbiz.qpic.cn/a/0?wx_fmt=png</thumburl>", "<avatar><![CDATA[http://wx.qlogo.cn/mmhead/1/0]]></avatar>", "<avatar>http://qq.com:80/a</avatar>",
            "<url>http://news.example/a</url>", "<dataurl>http://music.example/a.mp3</dataurl>", "<cdnthumburl>3057020100044b30</cdnthumburl>",
            "<emoji cdnurl=\"http://vweixinf.tc.qq.com/110/20401?m=1&amp;f=2\"/>", "<title>look at http://thumb.example/</title>", "<thumb><b>1</b></thumb><url>http://a.example</url>", "",
        )) assertEquals(xml, clean(xml))
        val long = "<cdnthumburl>" + "ab".repeat(200_000) + "</cdnthumburl><url>//</url>"
        assertEquals(long, clean(long))
    }

    @Test fun onlyCardsAndPicturesAreRead() {
        scope.install(NoReadTracking)
        val tracked = "<msg><appmsg><thumburl>http://evil.example/</thumburl></appmsg></msg>"
        fun received(type: Int) = message("wxid_a", tracked, type).also { scope.call(receive, Parcel(it)) }.content?.text
        assertEquals("<msg><appmsg><thumburl></thumburl></appmsg></msg>", received(49))
        assertEquals("<msg><appmsg><thumburl></thumburl></appmsg></msg>", received(754974769))
        assertEquals("somebody writes about XML", tracked, received(1))
    }
}
