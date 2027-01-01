package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.ForwardMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ForwardAnyTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results).apply {
        showsDialogs = true
        with(ForwardAny) { install() }
    }
    private val friend = Peer(PeerType.FRIEND, "wxid_a")

    private fun start() {
        menu.open(scope, TableMessage(34, field_msgSvrId = 7))
        menu.tap(scope, R.string.menu_forward_voice)
        scope.dialogs.last().answer(1, emptyList(), picked = listOf("wxid_b", "1@chatroom"))
    }

    @Test fun sendsToOneAfterTheOther() {
        start()
        val sent = ArrayList<Any>()
        while (scope.calls.isNotEmpty()) {
            val call = scope.calls.single().also { scope.calls.clear() }
            sent += call.request
            call.callback(CapResult.Ok(Unit))
            assertEquals("with a pause", 0, scope.calls.size)
            scope.runPosted()
        }
        assertEquals(listOf(Peer(PeerType.FRIEND, "wxid_b"), Peer(PeerType.GROUP, "1@chatroom")).map { ForwardMessage.Request(friend, "7", it) }, sent)
        assertEquals(1, scope.toasts.size)
        assertEquals("only for voices", false, R.string.menu_forward_voice in menu.open(scope, TableMessage(3)))
    }

    @Test fun stopsWhenWeChatRefuses() {
        start()
        scope.calls.single().callback(CapResult.Err(CapError(ErrorCode.NOT_FOUND, "")))
        scope.runPosted()
        assertEquals(1 to 1, scope.calls.size to scope.toasts.size)
    }
}
