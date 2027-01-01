package me.dartcv.nuke.capability.impl.conversation

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.HideConversation
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.query.defs.ConversationQueries
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class ConversationHandlersTest {
    private val host = FakeHost()
    private val context = FakeContext()
    private val mum = Peer(PeerType.FRIEND, "wxid_mum")
    private val club = Peer(PeerType.GROUP, "1@chatroom")

    @Before fun reset() {
        FakeDatabase.reset()
        WeChat.done.clear()
        WeChat.accepts = true
        WeChat.whileDeleting = {}
        // Id, own name, nickname, name of the group, unread, order, time in ms, type, packed values.
        FakeDatabase.tables["rconversation"] = listOf(
            row("wxid_mum", "Mum", "m", null, unread = 2, order = (1L shl 62) + 9_000, time = 9_000, type = 3 or 512),
            row("1@chatroom", "", null, "a, b", order = 8_000, time = 8_999, packed = packed(notify = 0)),
            row("officialaccounts", null, "Official", null, unread = 4, order = 7_000, time = 7_000),
            row("2@chatroom", null, "Work", null, order = 6_000, time = 6_000, packed = packed(notify = 1)),
            row("wxid_x", null, null, null, order = 5_000, time = 5_000),
        )
    }

    private fun row(id: String, own: String?, nickname: String?, group: String?, unread: Int = 0, order: Long, time: Long, type: Int = 3, packed: String? = null) =
        listOf(id, own, nickname, group, "$unread", "$order", "$time", "$type", packed)

    private fun packed(notify: Int): String = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).run {
            fun text(value: String) = value.toByteArray().let { writeShort(it.size); write(it) }
            write('{'.code)
            writeInt(1); writeInt(2); text("a text"); writeLong(3); writeInt(4); text(""); text("\u4f60"); writeInt(5); writeInt(6); text("b"); text("c")
            writeInt(notify); writeInt(0); text("more")
            write('}'.code)
        }
    }.toString(Charsets.ISO_8859_1.name())

    private fun <Q : Any, R : Any> Handler<Q, R>.ask(request: Q) = RecordingReply<R>().also { handle(context, request, it) }
    private fun queries(owner: String) = FakeQueries(FakeDatabase.queries + WeChat.queries, owner)
    private fun list(request: ListConversations.Request = ListConversations.Request()) = ListConversationsHandler(host, queries("conversation.list")).ask(request)
    private fun markRead(peer: Peer?) = MarkReadHandler(host, queries("conversation.mark_read")).ask(MarkRead.Request(peer))
    private fun mute(peer: Peer, muted: Boolean) = MuteConversationHandler(host, queries("conversation.mute")).ask(MuteConversation.Request(peer, muted))
    private fun pin(peer: Peer, pinned: Boolean) = PinConversationHandler(host, queries("conversation.pin")).ask(PinConversation.Request(peer, pinned))
    private fun hide(peer: Peer) = HideConversationHandler(host, queries("conversation.hide")).ask(HideConversation.Request(peer))
    private fun delete(peer: Peer) = DeleteHistoryHandler(host, queries("conversation.delete_history")).ask(DeleteHistory.Request(peer))

    /** As WeChat finds one of them alone. */
    private fun only(id: String) {
        FakeDatabase.tables["rconversation"] = FakeDatabase.tables.getValue("rconversation").filter { it[0] == id }
    }

    @Test fun listsWhatTheMainScreenShows() {
        val all = list().value!!
        assertEquals(
            listOf(
                Conversation(mum, "Mum", 2, isPinned = true, isMuted = true, time = 9),
                Conversation(club, "a, b", 0, isPinned = false, isMuted = true, time = 8),
                Conversation(Peer(PeerType.GROUP, "2@chatroom"), "Work", 0, isPinned = false, isMuted = false, time = 6),
                Conversation(Peer(PeerType.FRIEND, "wxid_x"), "wxid_x", 0, isPinned = false, isMuted = false, time = 5),
            ),
            all.conversations,
        )
        assertEquals(4, all.total)
        assertEquals(listOf("Work"), list(ListConversations.Request(name = "wO")).value!!.conversations.map { it.name })
        assertEquals(listOf("a, b") to 4, list(ListConversations.Request(offset = 1, limit = 1)).value!!.let { page -> page.conversations.map { it.name } to page.total })
    }

    @Test fun findsOneConversation() {
        only("wxid_mum")
        assertEquals(listOf(mum), list(ListConversations.Request(mum)).value!!.conversations.map { it.peer })
        assertEquals(listOf(listOf("wxid_mum")), FakeDatabase.asked.map { it.second })
        assertEquals(listOf("INVALID_ARGUMENT false"), list(ListConversations.Request(Peer(PeerType.GROUP, "wxid_mum"))).log)
    }

    @Test fun aGroupIsNotMutedWhenItsValuesAreNotToBeRead() {
        for (packed in listOf(null, "", "{", "{" + "\u007f".repeat(60))) {
            FakeDatabase.tables["rconversation"] = listOf(row("1@chatroom", null, null, "x", order = 1, time = 1, packed = packed))
            assertEquals(false, list().value!!.conversations.single().isMuted)
        }
    }

    @Test fun marksOneOrAllAsReadAndThenTellsTheServer() {
        FakeDatabase.tables["rconversation"] = listOf(listOf("wxid_mum"), listOf("gh_news"))
        assertEquals(2, markRead(null).value!!.marked)
        assertEquals(listOf("read wxid_mum", "read gh_news", "tell wxid_mum 1", "tell gh_news 1"), WeChat.done)
        WeChat.done.clear()
        assertEquals(1, markRead(mum).value!!.marked)
        assertEquals(0, markRead(club).value!!.marked)
        assertEquals(listOf("read wxid_mum", "tell wxid_mum 1"), WeChat.done)
    }

    @Test fun mutesFriendsAndGroups() {
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_mum", null, "m", null))
        FakeDatabase.tables["chatroom"] = listOf(listOf("1@chatroom", null, null, "a, b", null))
        assertEquals(listOf("ok"), mute(mum, true).log)
        assertEquals(listOf("ok"), mute(mum, false).log)
        assertEquals(listOf("ok"), mute(club, true).log)
        assertEquals(listOf("mute wxid_mum true", "unmute wxid_mum true", "1@chatroom notifies false"), WeChat.done)
        WeChat.accepts = false
        assertEquals(listOf("rejected 0 WeChat did not change the group"), mute(club, false).log)
        assertEquals(listOf("NOT_FOUND false"), mute(Peer(PeerType.FRIEND, "wxid_nobody"), true).log)
    }

    @Test fun pinsOnlyWhatIsNotPinned() {
        only("wxid_mum")
        assertEquals(listOf("ok"), pin(mum, true).log)
        assertEquals(emptyList<String>(), WeChat.done)
        assertEquals(listOf("ok"), pin(mum, false).log)
        reset()
        only("1@chatroom")
        assertEquals(listOf("ok"), pin(club, true).log)
        assertEquals(listOf("pin 1@chatroom true true"), WeChat.done)
    }

    @Test fun hidesAConversation() {
        only("1@chatroom")
        assertEquals(listOf("ok"), hide(club).log)
        assertEquals(listOf("hide 1@chatroom", "tell 1@chatroom 14"), WeChat.done)
    }

    @Test fun answersOnceTheMessagesAreGone() {
        only("wxid_mum")
        var log = listOf("not yet")
        val reply = RecordingReply<Unit>()
        WeChat.whileDeleting = { log = reply.log.toList() }
        DeleteHistoryHandler(host, queries("conversation.delete_history")).handle(context, DeleteHistory.Request(mum), reply)
        assertEquals(emptyList<String>(), log)
        assertEquals(listOf("ok"), reply.log)
        assertEquals(listOf("tell wxid_mum 15", "unpin wxid_mum true true", "delete [wxid_mum]", "drop wxid_mum"), WeChat.done)
    }

    @Test fun deletesNothingForACallerThatHasGone() {
        only("wxid_mum")
        context.isCanceled = true
        assertEquals(listOf("CANCELLED false"), delete(mum).log)
        assertEquals(emptyList<String>(), WeChat.done)
    }

    @Test fun refusesWhatIsNoConversation() {
        val official = Peer(PeerType.FRIEND, "officialaccounts")
        val answers = listOf(markRead(official), mute(official, true), pin(official, true), hide(official), delete(official))
        assertEquals(List(5) { listOf("INVALID_ARGUMENT false") }, answers.map { it.log })
        FakeDatabase.tables["rconversation"] = emptyList()
        assertEquals(List(3) { listOf("NOT_FOUND false") }, listOf(pin(mum, true), hide(mum), delete(mum)).map { it.log })
        assertEquals(emptyList<String>(), WeChat.done)
    }

    @Test fun nothingIsReadyWithoutAnAccountOrItsDatabase() {
        fun all() = listOf(list(), markRead(null), mute(mum, true), pin(mum, true), hide(mum), delete(mum)).map { it.log }
        FakeDatabase.isOpen = false
        assertEquals(List(6) { listOf("NOT_READY true") }, all())
        FakeDatabase.isOpen = true
        host.account = null
        assertEquals(List(6) { listOf("NOT_READY true") }, all())
        assertEquals(emptyList<String>(), WeChat.done)
    }
}

/** The parts of WeChat that change a conversation; [done] is what they were asked to do. */
internal object WeChat {
    val done = ArrayList<String>()
    var accepts = true
    var whileDeleting: () -> Unit = {}

    interface MessengerPart
    class Contact(val id: String)
    class Conversations {
        fun markRead(id: String) = true.also { done += "read $id" }
    }

    class Contacts {
        fun contact(id: String, create: Boolean) = Contact(id).takeIf { create }
    }

    class Messenger : MessengerPart {
        fun conversations() = Conversations()
        fun contacts() = Contacts()
    }

    interface Progress {
        fun isStopped(): Boolean
        fun done()
    }

    fun interface Result {
        fun invoke(result: Any?): Any?
    }

    class GroupNotifications {
        fun invoke(request: Any?, answer: Any?): Any? {
            request as JSONObject
            done += "${request.getString("group_id")} notifies ${request.getBoolean("notification_enabled")}"
            (answer as Result).invoke(JSONObject().put("success", accepts))
            return null
        }
    }

    object Statics {
        @JvmStatic fun part(type: Class<*>): Any? = Messenger().takeIf { type == MessengerPart::class.java }
        @JvmStatic fun tell(id: String, what: Int) = add("tell $id $what")
        @JvmStatic fun pin(id: String, list: Boolean, server: Boolean) = add("pin $id $list $server")
        @JvmStatic fun unpin(id: String, list: Boolean, server: Boolean) = add("unpin $id $list $server")
        @JvmStatic fun hide(id: String) = add("hide $id")
        @JvmStatic fun drop(id: String) = add("drop $id")
        @JvmStatic fun mute(contact: Contact, server: Boolean) = add("mute ${contact.id} $server")
        @JvmStatic fun unmute(contact: Contact, server: Boolean) = add("unmute ${contact.id} $server")
        @JvmStatic fun remark(contact: Contact, name: String) = add("remark ${contact.id} $name")
        @JvmStatic fun delete(ids: List<String>, progress: Progress) {
            add("delete $ids")
            whileDeleting()
            if (!progress.isStopped()) progress.done()
        }

        private fun add(what: String) {
            done += what
        }
    }

    private fun static(name: String) = methodOf(Statics::class.java, name)
    val queries: Map<Query, Any> = mapOf(
        ConversationQueries.MarkRead to methodOf(Conversations::class.java, "markRead"),
        ConversationQueries.Storage to methodOf(Messenger::class.java, "conversations"),
        ConversationQueries.Contact to methodOf(Contacts::class.java, "contact"),
        ConversationQueries.Contacts to methodOf(Messenger::class.java, "contacts"),
        ConversationQueries.Part to static("part"),
        ConversationQueries.Tell to static("tell"),
        ConversationQueries.Pin to static("pin"),
        ConversationQueries.Unpin to static("unpin"),
        ConversationQueries.Hide to static("hide"),
        ConversationQueries.Drop to static("drop"),
        ConversationQueries.DeleteMessages to static("delete"),
        ConversationQueries.MuteFriend to static("mute"),
        ConversationQueries.UnmuteFriend to static("unmute"),
        ConversationQueries.GroupNotifications to methodOf(GroupNotifications::class.java, "invoke"),
        ConversationQueries.Answer to methodOf(Result::class.java, "invoke"),
        ContactQueries.SetRemark to static("remark"),
    )
}
