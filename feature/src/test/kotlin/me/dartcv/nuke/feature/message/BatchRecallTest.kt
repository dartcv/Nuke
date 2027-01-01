package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchRecallTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results).apply {
        showsDialogs = true
        with(BatchRecall) { install() }
    }
    private val now = System.currentTimeMillis()

    private fun message(id: String?, age: Long, isOwn: Boolean = true) =
        ListMessages.Message(id, (now - age) / 1000, isOwn, if (isOwn) "wxid_me" else "wxid_a", Element.Text("x"))

    private fun start() {
        menu.open(scope, TableMessage(1, field_isSend = 1, field_msgSvrId = 2, field_createTime = now - 20_000))
        menu.tap(scope, R.string.menu_recall_from_here)
        scope.calls.removeLast().callback(
            CapResult.Ok(
                ListMessages.Response(
                    listOf(message(null, 1_000), message("4", 5_000), message("3", 10_000, isOwn = false), message("2", 20_000), message("1", 50_000)),
                ),
            ),
        )
        scope.runPosted()
    }

    @Test fun recallsOneAfterTheOther() {
        start()
        assertEquals("not without asking", 0, scope.calls.size)
        scope.dialogs.single().answer(1, emptyList())
        val recalled = ArrayList<String>()
        while (scope.calls.isNotEmpty()) {
            val call = scope.calls.single().also { scope.calls.clear() }
            recalled += (call.request as RecallMessage.Request).msgId
            call.callback(if (recalled.size == 1) CapResult.Ok(Unit) else CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "too old")))
            assertEquals("with a pause", 0, scope.calls.size)
            scope.runPosted()
        }
        assertEquals(listOf("2", "4"), recalled)
        assertEquals(listOf("1, 1"), scope.toasts)
    }

    @Test fun nothingHappensWhenTheUserCloses() {
        start()
        scope.dialogs.single().answer(0, emptyList())
        assertEquals(0, scope.calls.size)
    }
}
