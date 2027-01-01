package me.dartcv.nuke.feature.message

import android.view.View
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class KeepRecalledTest {
    private class Bubble : View(null) {
        var shade = 1f
        override fun setAlpha(alpha: Float) = Unit.also { shade = alpha }
    }

    @Suppress("UNUSED_PARAMETER")
    internal object Host {
        val messages = HashMap<Long, TableMessage>()

        @JvmStatic fun byServerId(talker: String, id: Long): TableMessage? = messages[id]?.takeIf { it.field_talker == talker }
        fun recall(talker: String?, id: Long, info: Any?, note: String?, announcement: String?, tag: String) = Unit
    }

    private fun method(name: String) = Host::class.java.declaredMethods.single { it.name == name }
    private val recall = method("recall")
    private val scope = FakeScope(FakeChat.queries + mapOf(MessageQueries.Recall to recall, MessageQueries.ByServerId to method("byServerId")))
    private val notes get() = scope.calls.map { it.request as AddNote.Request }

    @Before fun messages() {
        Host.messages.clear()
        Host.messages[1] = TableMessage(field_talker = GROUP, field_content = "wxid_a:\nhello", field_msgSvrId = 1)
        Host.messages[2] = TableMessage(field_talker = GROUP, field_content = "mine", field_isSend = 1, field_msgSvrId = 2)
        Host.messages[3] = TableMessage(field_talker = GROUP, field_content = "gone", field_type = 268445456, field_msgSvrId = 3)
        scope.install(KeepRecalled)
    }

    /** Whether WeChat takes the message back. */
    private fun recalled(id: Long, talker: String = GROUP): Boolean {
        var gone = false
        scope.call(recall, talker, id, null, "\"A\" recalled a message", null, "tag") { gone = true }
        return gone
    }

    @Test fun theMessageStaysAndANoteTells() {
        assertEquals(listOf(false, false), listOf(recalled(1), recalled(1)))
        assertEquals("told twice, noted once", listOf(Peer(PeerType.GROUP, GROUP)), notes.map { it.peer })
        assertTrue(notes.single().text.contains("\"A\" recalled a message"))
    }

    @Test fun weChatDealsWithTheRest() {
        assertTrue("the user's own", recalled(2))
        assertTrue("taken back before", recalled(3))
        assertTrue("not here yet", recalled(4))
        assertTrue("an official account", recalled(1, "gh_a"))
        assertEquals(emptyList<Any>(), notes)
    }

    @Test fun aKeptMessageIsPaleUntilTheFeatureEnds() {
        recalled(1)
        val bubble = Bubble()
        scope.show(Host.messages.getValue(1), Views(main = bubble))
        assertEquals(0.4f, bubble.shade)
        scope.show(Host.messages.getValue(2), Views(main = bubble))
        assertEquals("the row shows another one", 1f, bubble.shade)
        scope.show(Host.messages.getValue(1), Views(main = bubble))
        scope.close()
        scope.runPosted()
        assertEquals(1f, bubble.shade)
    }

    @Test fun showsOnlyWhatTheUserChose() {
        scope.values[KeepRecalled.display] = setOf<KeepRecalled.Display>()
        recalled(1)
        val bubble = Bubble()
        scope.show(Host.messages.getValue(1), Views(main = bubble))
        assertEquals(listOf(0, 1f), listOf(notes.size, bubble.shade))
    }

    @Test fun remembersTheLatest() {
        val file = File(Files.createTempDirectory("recalled").toFile(), "recalled")
        val messages = RecalledMessages(file, limit = 2)
        assertEquals(listOf(true, false, true, true), listOf(messages.add(1), messages.add(1), messages.add(2), messages.add(3)))
        val again = RecalledMessages(file, limit = 2)
        assertEquals(false, 3L in again)
        again.load()
        assertEquals(listOf(false, true, true), listOf(1L in again, 2L in again, 3L in again))
    }

    private companion object {
        const val GROUP = "1@chatroom"
    }
}
