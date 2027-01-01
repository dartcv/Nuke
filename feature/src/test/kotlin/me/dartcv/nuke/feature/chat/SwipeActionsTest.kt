package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.chat.SwipeActions.Action
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeActionsTest {
    private fun swipe(vararg to: Pair<Float, Float>) = Swipe(start = 10f, enough = 50f, x = 100f, y = 100f).also { for ((x, y) in to) it.move(x, y) }

    @Test fun aSwipeGoesFarEnoughToASide() {
        assertEquals(0f, swipe(95f to 100f).distance)
        assertEquals(-20f, swipe(80f to 105f).distance)
        assertFalse(swipe(80f to 105f).isEnough)
        assertTrue(swipe(80f to 105f, 40f to 130f).isEnough)
        assertEquals(50f, swipe(180f to 100f).shift)
    }

    @Test fun goingBackTakesItBack() = assertFalse(swipe(40f to 100f, 90f to 100f).isEnough)

    @Test fun scrollingIsNoSwipe() = assertEquals(0f, swipe(100f to 120f, 20f to 125f).distance)

    @Test fun quotesOnlyWhatWeChatQuotes() = with(SwipeActions) {
        fun fits(action: Action, message: TableMessage) = action.fits(StoredMessage(message))
        assertTrue(fits(Action.QUOTE, TableMessage(field_type = StoredMessage.STICKER)))
        assertTrue(fits(Action.QUOTE, TableMessage(field_type = StoredMessage.FILE)))
        assertFalse(fits(Action.QUOTE, TableMessage(field_type = StoredMessage.NOTE)))
        assertFalse(fits(Action.QUOTE, TableMessage(field_msgSvrId = 0)))
        assertFalse(fits(Action.QUOTE, TableMessage(field_talker = "gh_news")))
        assertTrue(fits(Action.COPY, TableMessage()))
        assertFalse(fits(Action.COPY, TableMessage(field_type = StoredMessage.PICTURE)))
    }
}
