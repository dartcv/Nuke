package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class QuoteJumpTest {
    class Chat {
        fun talker() = "1@chatroom"
    }

    enum class Source { TEXT, OTHER }

    /** WeChat's class for taps on quotes; [kept] is the id of the message that it finds. */
    @Suppress("UNUSED_PARAMETER")
    object Quotes {
        var kept = 7L
        val done = mutableListOf<String>()

        @JvmStatic fun open(chat: Chat, row: Any?, view: Any?, id: Long, talker: String, quote: String, a: Any?, b: Any?) = Unit

        @JvmStatic fun find(isGroup: Boolean, peer: String, id: Long, talker: String, quote: String, reason: String): TableMessage =
            TableMessage(field_msgId = kept).also { done += "find $isGroup $peer $id" }

        @JvmStatic fun go(chat: Chat, item: Any?, message: Any?, view: Any?, id: Long, talker: String, quote: String, source: Source) =
            Unit.also { done += "go $view $id $quote $source" }
    }

    private fun named(name: String) = Quotes::class.java.declaredMethods.single { it.name == name }

    private val scope = FakeScope(
        mapOf(
            ChatScreenQueries.OpenQuoted to named("open"),
            ChatScreenQueries.QuotedMessage to named("find"),
            ChatScreenQueries.GoToQuoted to named("go"),
            ChatScreenQueries.Talker to Chat::class.java.getDeclaredMethod("talker"),
        ),
    ).install(QuoteJump)

    private fun tap(row: Any?): List<String> {
        Quotes.done.clear()
        scope.call(named("open"), Chat(), row, "view", 3L, "1@chatroom", "quote", null, null) { Quotes.done += "open quote" }
        return Quotes.done.toList()
    }

    @Before fun reset() = Unit.also { Quotes.kept = 7 }

    @Test fun goesToTheMessage() = assertEquals(listOf("find true 1@chatroom 3", "go view 3 quote OTHER"), tap("row"))

    @Test fun opensTheQuoteOfAMessageThatIsGone() {
        Quotes.kept = 0
        assertEquals("open quote", tap("row").last())
    }

    @Test fun theOptionsTellTheListFromTheBar() {
        scope.change(QuoteJump.bar, false)
        assertEquals(listOf("open quote"), tap(null))
        assertEquals("go view 3 quote OTHER", tap("row").last())
    }
}
