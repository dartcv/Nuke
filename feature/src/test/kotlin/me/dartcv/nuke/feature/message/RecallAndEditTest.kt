package me.dartcv.nuke.feature.message

import android.view.View
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class RecallAndEditTest {
    class Field(var content: String) {
        fun getText(): CharSequence = content
    }

    class Bar(private val field: Field) : View(null) {
        fun editor() = field
        fun put(text: String) = Unit.also { field.content = text }
        override fun isShown() = true
    }

    private val field = Field("")
    private var openPeer = "wxid_a"
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(
        menu.results + FakeChat.queries + mapOf(
            ChatInputQueries.Editor to Bar::class.java.getDeclaredMethod("editor"), ChatInputQueries.SetText to Bar::class.java.getDeclaredMethod("put", String::class.java),
        ),
    ).apply {
        with(RecallAndEdit) { installWith { FakeChat.Group(FakeChat.ListView(FakeChat.Adapter(FakeChat.Context(openPeer))), Bar(field)) } }
    }

    private fun text(age: Long = 0, own: Int = 1, type: Int = 1) =
        TableMessage(type, "the text", field_isSend = own, field_msgSvrId = 9, field_createTime = System.currentTimeMillis() - age)

    private fun recall(result: CapResult<Unit> = CapResult.Ok(Unit)) {
        menu.open(scope, text())
        menu.tap(scope, R.string.menu_recall_edit)
        val call = scope.calls.last()
        assertEquals(RecallMessage.Request(Peer(PeerType.FRIEND, "wxid_a"), "9"), call.request)
        assertEquals("not before it is recalled", false, field.content.endsWith("text"))
        call.callback(result)
        scope.runPosted()
    }

    @Test fun theTextComesBack() {
        recall()
        assertEquals("the text", field.content)
        field.content = "begun"
        recall()
        assertEquals("begun\nthe text", field.content)
    }

    @Test fun nothingIsWrittenElsewhereOrAfterAFailure() {
        recall(CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "too old")))
        assertEquals(1, scope.toasts.size)
        openPeer = "wxid_b"
        recall()
        assertEquals("", field.content)
    }

    @Test fun onlyForTheUsersNewTexts() {
        val messages = listOf(text(), text(age = 200_000), text(own = 0), text(type = 3))
        assertEquals(listOf(true, false, false, false), messages.map { R.string.menu_recall_edit in menu.open(scope, it) })
    }
}
