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

class RepeatTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results).apply { with(Repeat) { install() } }

    @Test fun sendsTheMessageToItsOwnChat() {
        menu.open(scope, TableMessage(3, field_talker = "1@chatroom", field_msgSvrId = 9))
        menu.tap(scope, R.string.menu_repeat)
        val chat = Peer(PeerType.GROUP, "1@chatroom")
        val call = scope.calls.single()
        assertEquals(ForwardMessage.Request(chat, "9", chat), call.request)
        assertEquals(0, scope.toasts.size)
        call.callback(CapResult.Err(CapError(ErrorCode.NOT_FOUND, "gone")))
        assertEquals(1, scope.toasts.size)
    }

    @Test fun standsOnlyWhereItWorks() {
        val messages = listOf(
            TableMessage(1, field_msgSvrId = 9), TableMessage(34, field_msgSvrId = 9), TableMessage(1, field_msgSvrId = 0),
            TableMessage(1, field_talker = "gh_1", field_msgSvrId = 9),
        )
        assertEquals(listOf(true, true, false, false), messages.map { R.string.menu_repeat in menu.open(scope, it) })
    }
}
