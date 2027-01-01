package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Test

class QuoteNoteTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results).apply {
        showsDialogs = true
        with(QuoteNote) { install() }
    }
    private val message = TableMessage(1, "wxid_b:\nhello", field_talker = "1@chatroom")

    private fun tap() {
        menu.open(scope, message)
        menu.tap(scope, R.string.menu_quote_note)
    }

    @Test fun sendsWhatTheUserMadeOfIt() {
        scope.values[QuoteNote.note] = " by me "
        tap()
        assertEquals("hello", scope.dialogs.single().input?.text)
        scope.dialogs.single().answer(1, emptyList(), "hello you")
        assertEquals(SendMessage.Request(Peer(PeerType.GROUP, "1@chatroom"), Element.Text("hello you"), "by me"), scope.calls.single().request)
    }

    @Test fun asksForTheLineFirst() {
        tap()
        assertEquals(0 to 1, scope.dialogs.size to scope.toasts.size)
    }
}
