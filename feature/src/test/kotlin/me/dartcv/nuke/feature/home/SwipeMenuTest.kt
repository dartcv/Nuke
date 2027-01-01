package me.dartcv.nuke.feature.home

import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.HideConversation
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.SwipeMenu.Button
import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeMenuTest {
    private val scope = FakeScope().apply { showsDialogs = true }
    private val peer = Peer(PeerType.FRIEND, "wxid_a")
    private val now = Conversation(peer, "A", unread = 1, isPinned = true, isMuted = false, time = 0)

    private fun tap(button: Button) = with(SwipeMenu) { scope.act(button, now) }

    @Test fun eachButtonChangesTheConversation() {
        for (button in listOf(Button.PIN, Button.MUTE, Button.READ, Button.HIDE)) tap(button)
        assertEquals(
            listOf<Any>(PinConversation.Request(peer, false), MuteConversation.Request(peer, true), MarkRead.Request(peer), HideConversation.Request(peer)),
            scope.calls.map { it.request },
        )
    }

    @Test fun deletesOnlyWhatTheUserConfirmed() {
        tap(Button.DELETE)
        val dialog = scope.dialogs.single()
        dialog.answer(0, emptyList())
        assertEquals(0, scope.calls.size)
        dialog.answer(1, emptyList())
        assertEquals(DeleteHistory.Request(peer), scope.calls.single().request)
    }

    @Test fun findsTheButtonUnderTheFinger() {
        assertEquals(listOf(-1, 0, 0, 1, 1, -1), listOf(799f, 801f, 899f, 901f, 999f, 1000f).map { SwipeMenu.placeAt(it, right = 1000, width = 100f, count = 2) })
    }
}
