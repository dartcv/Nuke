package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoReplyTest {
    private val scope = FakeScope()
    private val friend = Peer(PeerType.FRIEND, "wxid_a")
    private val group = Peer(PeerType.GROUP, "1@chatroom")
    private var account = "wxid_me"
    private val sent = ArrayList<Pair<String, String>>()
    private var nextId = 0
    private val usual = AutoReply.minute

    @Before fun install() {
        scope.values[AutoReply.chats] = listOf(friend.id, group.id)
        scope.values[AutoReply.answers] = listOf("price|cost = Ask my shop", "no answer", "*=Later")
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, "Mia"))
                ListFriends -> CapResult.Ok(ListFriends.Response(emptyList<Friend>(), 0))
                ListGroups -> CapResult.Ok(ListGroups.Response(emptyList(), 0))
                ListGroupMembers -> CapResult.Ok(ListGroupMembers.Response("wxid_a", listOf(ListGroupMembers.Member("wxid_me", "Boss", false, null))))
                SendMessage -> (request as SendMessage.Request).let { sent += it.peer.id to (it.content as Element.Text).text }.let { CapResult.Ok(SendMessage.Response("1")) }
                else -> error("$capability")
            }
        }
        scope.install(AutoReply)
    }

    @After fun restore() {
        AutoReply.minute = usual
    }

    private fun arrives(text: String?, peer: Peer = friend, sender: String = "wxid_a", id: Int = ++nextId) =
        scope.publish(MessageReceived, MessageReceived.Payload(peer, sender, "$id", System.currentTimeMillis() / 1000 + 1, text?.let { Element.Text(it) } ?: Element.Other(3)))

    @Test fun theFirstLineThatFitsAnswersOnceAfterAPause() {
        arrives("What is the PRICE?", id = 7)
        assertEquals(emptyList<Any>(), sent)
        assertTrue(scope.posted.single().first in 5_000L..10_000L)
        scope.runPosted()
        arrives("What is the price?", id = 7)
        scope.runPosted()
        assertEquals(listOf("wxid_a" to "Ask my shop"), sent)
        arrives(null)
        scope.runPosted()
        assertEquals("wxid_a" to "Later", sent.last())
        assertEquals(2, RecordBook(scope.folder).all().size)
    }

    @Test fun severalMessagesInARowGetOneAnswer() {
        arrives("a")
        arrives("b")
        scope.runPosted()
        assertEquals(1, sent.size)
    }

    @Test fun nothingLeavesForAConversationOrATimeThatIsNotChosen() {
        arrives("a", Peer(PeerType.FRIEND, "wxid_x"), "wxid_x")
        scope.values[AutoReply.from] = 600
        scope.values[AutoReply.until] = 660
        AutoReply.minute = { 599 }
        arrives("a")
        AutoReply.minute = { 659 }
        arrives("a")
        AutoReply.minute = { 660 }
        scope.runPosted()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test fun whatChangesDuringThePauseCounts() {
        arrives("a")
        account = "wxid_other"
        scope.runPosted()
        account = "wxid_me"
        arrives("a")
        scope.values[AutoReply.chats] = emptyList<String>()
        scope.runPosted()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test fun aTalkWithAnotherRobotEnds() {
        scope.values[AutoReply.perHour] = 3
        repeat(10) {
            arrives("a")
            scope.runPosted()
        }
        assertEquals(3, sent.size)
    }

    @Test fun inAGroupOnlyItsNameCallsTheUser() {
        arrives("hello", group)
        arrives("@Bossy hello", group)
        arrives("@Boss\u2005own message", group, "wxid_me")
        scope.runPosted()
        assertEquals(emptyList<Any>(), sent)
        arrives("@Boss\u2005hello", group)
        scope.runPosted()
        scope.values[AutoReply.onlyMentions] = false
        arrives("hello", group)
        scope.runPosted()
        assertEquals(2, sent.size)
    }

    @Test fun aNameEndsWhereWeChatEndsIt() {
        assertTrue(mentions("hey @Al", "Al"))
        assertTrue(mentions("@Alan @Al ok", "Al"))
        assertFalse(mentions("@Alan", "Al"))
    }

    @Test fun anEveningReachesIntoTheNextMorning() {
        val evening = { minute: Int -> AutoReply.isBetween(minute, 1320, 420) }
        assertEquals(listOf(true, true, false), listOf(1320, 419, 420).map(evening))
        assertTrue(AutoReply.isBetween(5, 0, 0))
        assertNull(AutoReply.answerTo("a", listOf("=x", "a=", "b=x")))
    }
}
