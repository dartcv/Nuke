package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Intent
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroupMembers.Member
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.home.ConversationMenuStandIn
import me.dartcv.nuke.query.defs.InfoPageQueries
import org.junit.Assert.assertEquals
import org.junit.Test

/** The features that lead from one page to another or add a row to one. */
class ContactPagesTest {
    /** Counts what is opened; an Intent tells nothing in these tests. */
    class Screen : Activity() {
        var opened = 0
        override fun startActivity(intent: Intent) = Unit.also { opened++ }
    }

    private class Page(extras: Map<String, String>) : FakePage(extras) {
        var opened = 0
        override fun startActivity(intent: Intent) = Unit.also { opened++ }
    }

    private val menu = ConversationMenuStandIn()
    private val pages = listOf(InfoPageQueries.MemberMessages, InfoPageQueries.PersonPosts, InfoPageQueries.ChatPage).associateWith { Screen::class.java }
    private val scope = FakeScope(InfoPages.results() + (InfoPageQueries.PersonPage to Page::class.java) + pages + menu.results)

    /** The rows of the module on the page of [id], opened from [group]. */
    private fun rows(feature: FeatureEntry, page: FakePage): FakeRows {
        scope.install(feature)
        val rows = FakeRows(page).apply { fill("contact_info_invite_source") }
        scope.call(InfoPages.refresh, receiver = rows)
        return rows
    }

    private fun member(group: String?) = Page(listOfNotNull("Contact_User" to "b", group?.let { "Contact_ChatRoomId" to it }).toMap())

    @Test fun `a member's page leads to their messages`() {
        val page = member("1@chatroom")
        val rows = rows(MemberMessages, page)
        InfoPages.tap(scope, rows, rows.all[1])
        assertEquals(1, page.opened)
        assertEquals("outside of a group", 1, rows(MemberMessages, member(null)).all.size)
    }

    @Test fun `a member's page tells who brought them in`() {
        val members = mutableListOf(Member("b", null, isAdmin = false, inviter = "a"), Member("a", "Al", isAdmin = false, name = "Albert"))
        var friends = emptyList<Friend>()
        scope.answer = { capability, _ ->
            CapResult.Ok(if (capability === ListGroupMembers) ListGroupMembers.Response(null, members) else ListFriends.Response(friends, friends.size))
        }
        val rows = rows(ShowInviter, member("1@chatroom"))
        fun ask(): String {
            InfoPages.tap(scope, rows, rows.all[1])
            scope.runPosted()
            return rows.all[1].c().toString()
        }
        assertEquals("the name in the group", "Al", ask())
        friends = listOf(Friend(Peer(PeerType.FRIEND, "a"), "Uncle", "Albert", null))
        assertEquals("the user's own name", "Uncle", ask())
        friends = emptyList()
        members.removeAt(1)
        assertEquals("who has left", "a", ask())
        scope.answer = { _, _ -> CapResult.Err(CapError(ErrorCode.NOT_FOUND, "")) }
        ask()
        assertEquals(emptyList<Throwable>(), scope.failures)
    }

    @Test fun `an id leads to a page`() {
        val screen = Screen()
        scope.front = screen
        scope.showsDialogs = true
        scope.install(OpenById).tap(OpenById.open)
        scope.dialogs.single().answer(button = 1, chosen = emptyList(), typed = "wxid_a")
        scope.dialogs.single().answer(button = 2, chosen = emptyList(), typed = " 1@chatroom ")
        assertEquals(2, screen.opened)
        scope.dialogs.single().answer(button = 2, chosen = emptyList(), typed = " ")
        assertEquals(2, screen.opened)
    }

    @Test fun `friends have an entry for their Moments`() {
        val screen = Screen()
        scope.front = screen
        scope.install(OpenMoments)
        assertEquals(1, menu.open(scope, "1@chatroom").size)
        val own = menu.open(scope, "wxid_a").keys.single { it != 4 }
        menu.tap(scope, own)
        assertEquals(1, screen.opened)
    }
}
