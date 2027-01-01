package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.moments.CommentPost
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.automation.AiAccess
import me.dartcv.nuke.feature.automation.AiClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AiCommentTest {
    private val scope = FakeScope().apply { showsDialogs = true }
    private val author = Peer(PeerType.FRIEND, "wxid_a")

    @After fun forget() {
        AiAccess.client = null
    }

    private fun draft() = with(AiComment) { scope.draft(author, "7", "A day at the sea") }.also { scope.runPosted() }

    @Test fun onlyTheUserSendsTheDraft() {
        AiAccess.client = { AiClient("https://ai.example", "m", "") { _, _, _ -> """{"choices":[{"message":{"role":"assistant","content":"Lovely"}}]}""" } }
        draft()
        assertEquals("Lovely", scope.dialogs.single().input?.text)
        scope.dialogs.single().answer(0, emptyList(), "Lovely")
        assertEquals(emptyList<Any>(), scope.calls)
        scope.dialogs.single().answer(1, emptyList(), "Lovely sea ")
        assertEquals(CommentPost.Request(author, "7", Element.Text("Lovely sea")), scope.calls.single().request)
    }

    @Test fun withoutAProviderThereIsNoDraft() {
        draft()
        assertEquals(0, scope.dialogs.size)
        assertEquals(2, scope.toasts.size)
    }
}
