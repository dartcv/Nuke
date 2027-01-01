package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Group
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.AcceptRequest
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.ServerMessagesTest.Parcel
import me.dartcv.nuke.feature.message.ServerMessagesTest.Received
import me.dartcv.nuke.feature.message.ServerMessagesTest.Text
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** New friends, new groups and who is no longer in one. */
class NewContactsTest {
    object Host {
        @JvmStatic fun insert(message: Any): Long = message.hashCode().toLong()
        @JvmStatic fun receive(parcel: Any): String = "stored $parcel"
    }

    private val insert = Host::class.java.getMethod("insert", Any::class.java)
    private val receive = Host::class.java.getMethod("receive", Any::class.java)
    private val scope = FakeScope(
        mapOf(MessageQueries.Insert to insert, MessageQueries.Receive to receive, MessageQueries.Received to Parcel::class.java.getField("message")),
    )
    private var account = "wxid_me"
    private val groups = arrayListOf("1@chatroom")
    private var members = listOf(member("wxid_me"), member("wxid_a", "Al", "Albert"), member("wxid_b", null, "Bea"))
    private var owner = "wxid_a"
    private var result: CapResult<Any> = CapResult.Ok(Unit)
    private val done = ArrayList<Any>()

    /** How often a new friend is not in the list yet. */
    private var misses = 0

    private fun member(id: String, nickname: String? = null, name: String? = null) = ListGroupMembers.Member(id, nickname, false, name)

    @Before fun answers() {
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, "me"))
                ListGroups -> CapResult.Ok(ListGroups.Response(groups.map { Group(Peer(PeerType.GROUP, it), it, null) }, groups.size))
                ListGroupMembers -> CapResult.Ok(ListGroupMembers.Response(owner, members))
                SetRemark -> (if (misses-- > 0) CapResult.Err(CapError(ErrorCode.NOT_FOUND, "")) else result).also { done += request }
                MuteConversation, AcceptRequest, AddNote -> result.also { done += request }
                else -> error("$capability")
            }
        }
    }

    private fun arrives(group: String, type: Int) = scope.call(insert, TableMessage(field_talker = group, field_type = type)) { 1L }
    private fun muted() = done.map { (it as MuteConversation.Request).peer.id }

    @Test fun onlyAGroupThatBeginsWithANoteIsNew() {
        scope.install(MuteNewGroups)
        arrives("1@chatroom", 10000)
        arrives("2@chatroom", 1)
        arrives("2@chatroom", 10000)
        arrives("wxid_a", 10000)
        arrives("3@chatroom", 10000)
        scope.runPosted()
        arrives("3@chatroom", 10000)
        scope.runPosted()
        assertEquals(listOf("3@chatroom"), muted())
    }

    @Test fun anOwnGroupStaysAndAFailureIsTriedAgain() {
        scope.install(MuteNewGroups)
        owner = "wxid_me"
        arrives("2@chatroom", 10000)
        scope.runPosted()
        owner = "wxid_a"
        result = CapResult.Err(CapError(ErrorCode.NOT_READY, ""))
        arrives("3@chatroom", 10000)
        repeat(9) { scope.runPosted() }
        assertEquals(List(5) { "3@chatroom" }, muted())
    }

    @Test fun whatAnotherAccountHasIsNotNew() {
        scope.install(MuteNewGroups)
        account = "wxid_other"
        groups += "2@chatroom"
        arrives("2@chatroom", 10000)
        scope.runPosted()
        assertEquals(emptyList<String>(), muted())
    }

    private fun request(text: String, who: String = "wxid_new", opcode: Int = 2, more: String = "") =
        "<msg fromusername=\"$who\" fromnickname=\"New &amp; nice\" content=\"$text\" opcode=\"$opcode\" ticket=\"v4\">$more</msg>"

    private fun asks(text: String, who: String = "wxid_new", opcode: Int = 2, more: String = "") {
        val message = Received().apply {
            from = Text().apply { this.text = "fmessage" }
            type = 37
            content = Text().apply { this.text = request(text, who, opcode, more) }
        }
        scope.call(receive, Parcel(message)) { "stored" }
        repeat(2) { scope.runPosted() }
    }

    private fun accepted() = done.filterIsInstance<AcceptRequest.Request>().map { it.peer.id }

    @Test fun nobodyIsAcceptedWithoutAWord() {
        scope.install(AcceptRequests)
        asks("I am Bob")
        scope.values[AcceptRequests.words] = listOf("", "From Work ")
        asks("I am Bob")
        asks("Bob from work", "wxid_bob")
        asks("Bob from work", "wxid_bob")
        asks("from work", "wxid_reply", opcode = 5)
        asks("from work", "wxid_bad", more = "<Antispam isSuspiciousUser=\"1\"/>")
        assertEquals(listOf("wxid_bob"), accepted())
        scope.values[AcceptRequests.everybody] = true
        scope.values[AcceptRequests.most] = 2
        asks("", "wxid_c")
        asks("", "wxid_d")
        assertEquals("only so many a day", listOf("wxid_bob", "wxid_c"), accepted())
    }

    @Test fun aNewFriendGetsANameOnceTheFriendIsThere() {
        scope.values[AcceptRequests.everybody] = true
        scope.values[AcceptRequests.remark] = "{name}!"
        scope.install(AcceptRequests)
        misses = 1
        asks("hi")
        repeat(3) { scope.runPosted() }
        assertEquals(List(2) { SetRemark.Request(Peer(PeerType.FRIEND, "wxid_new"), "New & nice!") }, done.drop(1))
        assertEquals(0, scope.posted.size)
    }

    @Test fun anythingElseIsNoRequest() {
        assertNull(AcceptRequests.askingOf("hello"))
        assertNull(AcceptRequests.askingOf(request("x", who = "weixin")))
        assertNull(AcceptRequests.askingOf(request("x", who = "")))
    }

    @Test fun remarks() {
        assertEquals("Al 1970-01-02", remarkOf("{name} {date}", "Al", 129_600_000))
        assertEquals("70", remarkOf("{date}", "{date}", 129_600_000, "yy"))
        assertNull(remarkOf(" {name} ", "", 0))
        assertEquals(50, remarkOf("{name}", "a".repeat(80), 0)?.length)
    }

    private fun notes() = done.map { (it as AddNote.Request).text }.also { done.clear() }

    @Test fun tellsWhoHasGoneOrChanged() {
        scope.values[WatchMembers.groups] = listOf("1@chatroom", "wxid_a")
        scope.install(WatchMembers)
        scope.runPosted()
        scope.runPosted()
        assertEquals("the first list tells nothing", emptyList<String>(), notes())
        members = listOf(member("wxid_me"), member("wxid_b", "B.", "Bea"), member("wxid_c", null, "Cy"))
        scope.runPosted()
        val note = notes().single()
        assertEquals(2, note.lines().size)
        assertEquals(listOf("Al, wxid_a", "Bea, B."), note.lines().map { it.substringAfter(' ') })
        scope.runPosted()
        assertEquals(emptyList<String>(), notes())
        members = listOf(member("wxid_b"))
        scope.runPosted()
        assertEquals("the user is not in the group any more", emptyList<String>(), notes())
    }
}
