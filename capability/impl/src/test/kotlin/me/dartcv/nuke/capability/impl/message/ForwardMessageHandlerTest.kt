package me.dartcv.nuke.capability.impl.message

import android.content.Context
import android.content.ContextWrapper
import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.ForwardMessage
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ForwardMessageHandlerTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_talker: String, val field_msgSvrId: Long, val field_type: Int, val field_content: String = "", val field_imgPath: String? = null) {
        val field_isSend = 0
    }

    /** As in [FileSenderTest]. */
    class Upload(val file: String, val kind: Int) {
        init { check(isOnMain) { "looper and serial is null!" } }
    }

    class Queue {
        fun add(upload: Upload): Boolean = Unit.let { Host.sent += listOf(upload.file, upload.kind) }.let { true }
    }

    object Host {
        val messages = ArrayList<Message>()
        val sent = ArrayList<List<Any?>>()
        private val application = ContextWrapper(null)

        @JvmStatic fun find(talker: String, id: Long) = messages.find { it.field_msgSvrId == id }
        @JvmStatic fun application(): Context = application
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @JvmStatic fun copy(to: String, file: String, length: Int): String? = if (file == "gone") null else "$file for $to, $length ms"
        @JvmStatic fun forward(context: Context, to: String, message: Message, fromGroup: Boolean, flag: Boolean, batch: String) = Unit.also {
            sent += listOf(to, message.field_msgSvrId, fromGroup, batch)
        }
    }

    private val queries = FakeQueries(
        FakeDatabase.queries + mapOf(
            MessageQueries.ByServerId to methodOf(Host::class.java, "find"),
            MessageQueries.Application to methodOf(Host::class.java, "application"),
            MessageQueries.Forward to methodOf(Host::class.java, "forward"),
            MessageQueries.CopyVoice to methodOf(Host::class.java, "copy"),
            MessageQueries.NewVoiceUpload to Upload::class.java.getConstructor(String::class.java, Int::class.java),
            MessageQueries.Queue to methodOf(Host::class.java, "queue"),
            MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
        ),
        "message.forward",
    )
    private val handler = ForwardMessageHandler(FakeHost(), queries).apply { onMain = { work -> isOnMain = true; work(); isOnMain = false } }
    private val club = Peer(PeerType.GROUP, "1@chatroom")
    private val friend = Peer(PeerType.FRIEND, "wxid_a")

    @Before fun reset() {
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_a", null, "A", null))
        FakeDatabase.tables["chatroom"] = listOf(listOf("1@chatroom", null, "Club", null, null))
        Host.messages.clear()
        Host.sent.clear()
        Host.messages += listOf(Message("1@chatroom", 5, 3), Message("1@chatroom", 6, 50), Message("wxid_a", 7, 419430449))
    }

    private fun forward(from: Peer, id: String, to: Peer) =
        RecordingReply<Unit>().also { handler.handle(FakeContext(), ForwardMessage.Request(from, id, to), it) }.log.single()

    @Test fun givesTheMessageToWeChat() {
        assertEquals("ok", forward(club, "5", friend))
        assertEquals("the same conversation", "ok", forward(club, "5", club))
        assertEquals(listOf(listOf("wxid_a", 5L, true, ""), listOf("1@chatroom", 5L, true, "")), Host.sent)
    }

    @Test fun sendsACopyOfAVoice() {
        Host.messages += listOf(
            Message("1@chatroom", 11, 34, "wxid_b:2400:1\n", "a"), Message("wxid_a", 12, 34, "wxid_a:1000:0:\n", "b"),
            Message("wxid_a", 13, 34, "wxid_a:1000:0\n", "gone"), Message("wxid_a", 14, 34, "<msg/>", "c"),
        )
        assertEquals("ok", forward(club, "11", friend))
        assertEquals("ok", forward(friend, "12", club))
        assertEquals(listOf(listOf("a for wxid_a, 2400 ms", 1), listOf("b for 1@chatroom, 1000 ms", 1)), Host.sent)
        assertEquals("without the file or the length", 0, listOf(forward(friend, "13", club), forward(friend, "14", club)).count { it == "ok" })
        assertEquals(2, Host.sent.size)
    }

    @Test fun saysWhatItCannot() {
        val answers = listOf(
            forward(club, "6", friend), forward(friend, "7", club), forward(friend, "5", club), forward(club, "x", club),
            forward(club, "5", Peer(PeerType.FRIEND, "wxid_b")), forward(club, "5", Peer(PeerType.GROUP, "wxid_a")),
        )
        assertEquals(emptyList<Any>(), Host.sent)
        assertEquals(6, answers.count { it != "ok" })
    }

    private companion object {
        var isOnMain = false
    }
}
