package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AddNoteHandlerTest {
    object Host {
        val notes = ArrayList<List<Any?>>()

        @JvmStatic
        fun note(talker: String, people: List<*>?, text: String, link: Boolean, url: String, side: Int) = Unit.also {
            notes += listOf(talker, people, text, link, url, side)
        }
    }

    private val host = FakeHost()
    private val handler = AddNoteHandler(host, FakeQueries(mapOf(MessageQueries.NewNote to methodOf(Host::class.java, "note")), "message.add_note"))

    @Before fun reset() = Host.notes.clear()

    private fun add(peer: Peer, text: String = "kept") = RecordingReply<Unit>().also { handler.handle(FakeContext(), AddNote.Request(peer, text), it) }.log

    @Test fun storesTheTextAsItIs() {
        assertEquals(listOf("ok"), add(Peer(PeerType.GROUP, "1@chatroom"), "100%s \$1"))
        assertEquals(listOf(listOf("1@chatroom", null, "100% s \$1", false, "", 2)), Host.notes)
    }

    @Test fun refusesOtherConversationsAndNobody() {
        assertEquals(1, add(Peer(PeerType.FRIEND, "gh_1")).size)
        host.account = null
        add(Peer(PeerType.FRIEND, "wxid_a"))
        assertEquals(emptyList<Any>(), Host.notes)
    }
}
