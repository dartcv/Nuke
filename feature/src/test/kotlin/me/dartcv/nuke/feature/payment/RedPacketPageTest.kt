package me.dartcv.nuke.feature.payment

import android.app.Activity
import android.content.Intent
import android.widget.Button
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.contacts.FakePage
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.PaymentQueries
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Red packets opened with the button on WeChat's page; the page and its requests are stand-ins. */
class RedPacketPageTest {
    private class Chat : Activity() {
        var opened = 0
        override fun startActivity(intent: Intent) = Unit.also { opened++ }
    }

    private class Open : Button(null) {
        var isThere = true
        var pressed = 0
        override fun isShown() = isThere
        override fun isEnabled() = true
        override fun performClick() = true.also { pressed++ }
    }

    private class Page(vararg extras: Pair<String, String>) : FakePage(extras.toMap()) {
        @JvmField val button: Button = Open()
        var closed = 0
        val open get() = button as Open
        override fun finish() = Unit.also { closed++ }
        @Suppress("unused", "UNUSED_PARAMETER") fun onSceneEnd(kind: Int, code: Int, text: String?, request: Any): Boolean = true
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    class Ask {
        fun onGYNetEnd(code: Int, text: String?, answer: JSONObject?) = Unit
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    class Opening {
        fun onGYNetEnd(code: Int, text: String?, answer: JSONObject?) = Unit
    }

    private fun methodOf(type: Class<*>, name: String) = type.declaredMethods.single { it.name == name }

    private val insert = OpenRedPacketsTest.Table::class.java.getDeclaredMethod("insert", OpenRedPacketsTest.Message::class.java)
    private val update = methodOf(OpenRedPacketsTest.Table::class.java, "update")
    private val asked = methodOf(Ask::class.java, "onGYNetEnd")
    private val opened = methodOf(Opening::class.java, "onGYNetEnd")
    private val end = methodOf(Page::class.java, "onSceneEnd")
    private val scope = FakeScope(
        mapOf(
            MessageQueries.Insert to insert, MessageQueries.Update to update, PaymentQueries.RedPacketAsked to asked, PaymentQueries.RedPacketOpened to opened,
            PaymentQueries.RedPacketPage to Page::class.java, PaymentQueries.RedPacketPageEnd to end,
            PaymentQueries.RedPacketButton to Page::class.java.getDeclaredField("button"),
        ),
    )
    private val chat = Chat()
    private val page = Page(RedPacketPage.OURS to "1")
    private val records get() = RecordBook(scope.folder).all()

    /** What happens while the feature waits for the page. */
    private var meanwhile = {}

    @Before fun start() {
        OpenRedPackets.now = { 1_000_000_060_000 }
        OpenRedPackets.wait = { _, _ -> meanwhile() }
        scope.answer = { capability, _ -> if (capability === GetAccount) CapResult.Ok(GetAccount.Response("me", null)) else error("No request of its own: $capability") }
        scope.change(OpenRedPackets.method, OpenRedPackets.Method.CLICK)
        scope.front = chat
        scope.install(OpenRedPackets)
    }

    @After fun leave() {
        OpenRedPackets.now = System::currentTimeMillis
        OpenRedPackets.wait = { latch, ms -> latch.await(ms, TimeUnit.MILLISECONDS) }
    }

    private fun arrive(id: Long = 1, more: String = "") {
        scope.call(insert, OpenRedPacketsTest.Message(id, "1@chatroom", more)) { 1L }
        scope.runPosted()
    }

    private fun show(activity: Activity) {
        scope.front = activity
        scope.fronts.forEach { it(activity, true) }
    }

    /** The page's request ends with the server's [json], or without it. */
    private fun finish(on: Page, json: String?, kind: Int = 0, text: String? = null, request: Any = Ask()) {
        if (json != null) scope.call(if (request is Ask) asked else opened, 0, "", JSONObject(json), receiver = request)
        scope.call(end, kind, kind, text, request, receiver = on) { true }
    }

    /** WeChat's page comes up and shows its button, which is pressed then. */
    private fun press() {
        scope.runPosted()
        show(page)
        finish(page, CLOSED)
        scope.runPosted()
    }

    @Test fun pressesTheButtonAndComesBack() {
        val details = Page("key_sendid" to "s1")
        meanwhile = {
            press()
            assertEquals(1, page.open.pressed)
            finish(page, """{"receiveStatus":2,"amount":1230}""", request = Opening())
            show(details)
            show(chat)
        }
        arrive()
        assertEquals(listOf(1, 0, 1), listOf(chat.opened, page.closed, details.closed))
        assertEquals(listOf(Outcome.DONE), records.map { it.outcome })
        assertEquals(1, scope.toasts.size)
    }

    @Test fun closesThePageOfAnEmptyOne() {
        meanwhile = {
            scope.runPosted()
            show(page)
            finish(page, """{"hbStatus":4}""")
            scope.runPosted()
        }
        arrive()
        assertEquals(listOf(0, 1), listOf(page.open.pressed, page.closed))
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
    }

    @Test fun somebodyElseMayBeFaster() {
        meanwhile = {
            press()
            finish(page, """{"hbStatus":4,"receiveStatus":0}""", request = Opening())
        }
        arrive()
        assertEquals(listOf(1, 1), listOf(page.open.pressed, page.closed))
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
    }

    @Test fun triesAgainWhileWeChatIsNotInFront() {
        scope.front = null
        meanwhile = { scope.runPosted() }
        arrive()
        assertEquals("nothing happened yet", emptyList<Any>(), records)
        scope.front = chat
        meanwhile = {
            press()
            finish(page, """{"receiveStatus":2,"amount":1}""", request = Opening())
        }
        scope.runPosted()
        assertEquals(listOf(Outcome.DONE), records.map { it.outcome })
    }

    @Test fun givesUpWhenWeChatStaysAway() {
        scope.front = null
        meanwhile = { scope.runPosted() }
        arrive()
        repeat(5) { scope.runPosted() }
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
        assertEquals(0, chat.opened)
    }

    @Test fun waitsWhileAnotherRedPacketIsOnTheScreen() {
        val other = Page()
        scope.front = other
        meanwhile = { scope.runPosted() }
        arrive()
        assertEquals("later perhaps", listOf(0, 0), listOf(chat.opened, records.size))
        repeat(5) { scope.runPosted() }
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
        assertEquals(0, other.closed)
    }

    @Test fun leavesThePagesOfTheUserAlone() {
        val own = Page()
        meanwhile = {
            scope.runPosted()
            show(own)
            finish(own, CLOSED)
            scope.runPosted()
        }
        arrive()
        assertEquals(listOf(0, 0), listOf(own.open.pressed, own.closed))
    }

    @Test fun theUserMayCloseThePage() {
        meanwhile = {
            scope.runPosted()
            show(page)
            show(chat)
            finish(page, CLOSED)
            scope.runPosted()
        }
        arrive()
        assertEquals(0, page.open.pressed)
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
    }

    @Test fun whatWeChatAsksIsLeftToTheUser() {
        meanwhile = {
            press()
            finish(page, null, kind = 1000, text = "Who are you?", request = Opening())
        }
        arrive()
        assertEquals("the page stays", 0, page.closed)
        assertEquals(listOf(Outcome.FAILED to "Who are you?"), records.map { it.outcome to it.detail })
    }

    @Test fun withoutAButtonThereIsNothingToPress() {
        page.open.isThere = false
        meanwhile = {
            press()
            repeat(20) { scope.runPosted() }
        }
        arrive()
        assertEquals(listOf(0, 0), listOf(page.open.pressed, page.closed))
        assertEquals(listOf(Outcome.FAILED), records.map { it.outcome })
    }

    @Test fun neverPressesBehindSomethingElse() {
        meanwhile = {
            scope.runPosted()
            show(page)
            finish(page, CLOSED)
            scope.front = Activity()
            repeat(20) { scope.runPosted() }
        }
        arrive()
        assertEquals(0, page.open.pressed)
    }

    @Test fun withoutAnAnswerAfterThePressItCountsAsDone() {
        meanwhile = { press() }
        arrive()
        repeat(5) { scope.runPosted() }
        assertEquals("not once more", listOf(1, 1), listOf(chat.opened, page.open.pressed))
        assertEquals(listOf(Outcome.UNKNOWN), records.map { it.outcome })
    }

    @Test fun doesNotPressOnceItGaveUp() {
        meanwhile = {
            scope.runPosted()
            show(page)
            finish(page, CLOSED)
        }
        arrive()
        meanwhile = {}
        scope.runPosted()
        assertEquals("the page is of no more use", listOf(0, 1), listOf(page.open.pressed, page.closed))
    }

    @Test fun whatTheUserOpenedBeforeIsClosedAgain() {
        val details = Page("key_sendid" to "s1")
        meanwhile = {
            scope.runPosted()
            show(details)
            show(chat)
        }
        arrive()
        assertEquals(1, details.closed)
        assertEquals(emptyList<Any>(), records)
    }

    @Test fun thoseForOthersBringUpNoPage() {
        arrive(more = "<exclusive_recv_username>other</exclusive_recv_username>")
        scope.runPosted()
        assertEquals(0, chat.opened)
        assertEquals(emptyList<Any>(), records)
    }

    private companion object {
        /** The server says that there is something in it. */
        const val CLOSED = """{"hbStatus":2,"receiveStatus":0}"""
    }
}
