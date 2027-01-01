package me.dartcv.nuke.feature.home

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.Batch.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchTest {
    private val scope = FakeScope().apply { showsDialogs = true }
    private val start = with(Batch) { scope.starter() }
    private val peers = listOf("a", "b@chatroom", "c").map { Conversations.peerOf(it)!! }

    private fun choose(action: Action) {
        start()
        scope.dialogs.last().answer(null, listOf(action.ordinal))
        val list = peers.mapIndexed { i, peer -> Conversation(peer, peer.id, 0, false, i == 0, 0) }
        scope.calls.removeLast().callback(CapResult.Ok(ListConversations.Response(list, list.size)))
        scope.runPosted()
    }

    @Test fun doesOneAfterTheOther() {
        choose(Action.MUTE)
        assertEquals("the first is muted", listOf("b@chatroom", "c"), scope.dialogs.last().items)
        scope.dialogs.last().answer(1, listOf(0, 1))
        assertEquals(listOf<Any>(MuteConversation.Request(peers[1], true)), scope.calls.map { it.request })
        start()
        assertEquals("it is at work", 2, scope.dialogs.size)
        scope.calls[0].callback(CapResult.Ok(Unit))
        scope.runPosted()
        assertEquals(MuteConversation.Request(peers[2], true), scope.calls[1].request)
        scope.calls[1].callback(CapResult.Ok(Unit))
        scope.runPosted()
        start()
        assertEquals(3, scope.dialogs.size)
    }

    @Test fun asksBeforeItDeletes() {
        choose(Action.DELETE)
        scope.dialogs.last().answer(1, listOf(2))
        assertEquals(0, scope.calls.size)
        scope.dialogs.last().answer(1, emptyList())
        assertEquals(DeleteHistory.Request(peers[2]), scope.calls.single().request)
    }
}
