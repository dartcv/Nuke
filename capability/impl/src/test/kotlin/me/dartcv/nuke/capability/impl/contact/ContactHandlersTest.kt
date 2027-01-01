package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.group.ListGroupsHandler
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Group
import me.dartcv.nuke.capability.model.OfficialAccount
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.contact.ListOfficial
import me.dartcv.nuke.capability.spec.group.ListGroups
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ContactHandlersTest {
    private val host = FakeHost()

    @Before fun reset() {
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf(
            listOf("wxid_mum", "Mum", "m", "https://a"), listOf("ben-1990", "", "Ben", ""), listOf("1@openim", null, "Carl", null),
        )
        FakeDatabase.tables["chatroom"] = listOf(
            listOf("1@chatroom", "My club", "Club", "a, b", "https://g"), listOf("2@chatroom", "", "Work", "c, d", ""),
            listOf("3@chatroom", null, null, "e, f", null), listOf("4@im.chatroom", null, "", " ", null),
        )
    }

    private fun friends(request: ListFriends.Request = ListFriends.Request()) = RecordingReply<ListFriends.Response>().also {
        ListFriendsHandler(host, FakeQueries(FakeDatabase.queries, "contact.list_friends")).handle(FakeContext(), request, it)
    }

    private fun groups(request: ListGroups.Request = ListGroups.Request()) = RecordingReply<ListGroups.Response>().also {
        ListGroupsHandler(host, FakeQueries(FakeDatabase.queries, "group.list")).handle(FakeContext(), request, it)
    }

    private fun official(request: ListOfficial.Request = ListOfficial.Request()) = RecordingReply<ListOfficial.Response>().also {
        ListOfficialHandler(host, FakeQueries(FakeDatabase.queries, "contact.list_official")).handle(FakeContext(), request, it)
    }

    private fun friend(id: String, name: String, nickname: String, avatar: String?) = Friend(Peer(PeerType.FRIEND, id), name, nickname, avatar)
    private fun group(id: String, name: String, avatar: String?) = Group(Peer(PeerType.GROUP, id), name, avatar)

    @Test fun friendsWithTheUsersOwnNames() {
        val expected = listOf(friend("wxid_mum", "Mum", "m", "https://a"), friend("ben-1990", "Ben", "Ben", null), friend("1@openim", "Carl", "Carl", null))
        assertEquals(ListFriends.Response(expected, 3), friends().value)
    }

    @Test fun onlyPeopleAreFriends() {
        FakeDatabase.tables["rcontact"] = listOf("wxid_me", "gh_0123456789ab", "filehelper", "1@chatroom", "a@stranger", "wxid_x").map { listOf(it, null, null, null) }
        assertEquals(listOf(friend("wxid_x", "wxid_x", "", null)), friends().value!!.friends)
    }

    @Test fun friendsByNameInPages() {
        assertEquals(listOf("Ben"), friends(ListFriends.Request(name = "bE")).value!!.friends.map { it.name })
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_a", "Dad", "Peter", null))
        assertEquals("by nickname", 1, friends(ListFriends.Request(name = "pet")).value!!.total)
        reset()
        val page = friends(ListFriends.Request(offset = 1, limit = 1)).value!!
        assertEquals(listOf("Ben") to 3, page.friends.map { it.name } to page.total)
        assertEquals(ListFriends.Response(emptyList(), 3), friends(ListFriends.Request(offset = 5)).value)
    }

    @Test fun groupsWithTheNameThatWeChatShows() {
        val expected = listOf(
            group("1@chatroom", "My club", "https://g"), group("2@chatroom", "Work", null), group("3@chatroom", "e, f", null), group("4@im.chatroom", "4@im.chatroom", null),
        )
        assertEquals(ListGroups.Response(expected, 4), groups().value)
        assertEquals("of the account alone", listOf(listOf("wxid_me")), FakeDatabase.asked.map { it.second })
    }

    @Test fun groupsByNameInPages() {
        assertEquals(listOf("2@chatroom"), groups(ListGroups.Request(name = "wORK")).value!!.groups.map { it.peer.id })
        val page = groups(ListGroups.Request(offset = 2, limit = 1)).value!!
        assertEquals(listOf("3@chatroom") to 4, page.groups.map { it.peer.id } to page.total)
    }

    @Test fun officialAccountsInPages() {
        FakeDatabase.tables["rcontact"] = listOf(
            listOf("gh_news", "", "News", "https://n"), listOf("gh_shop@app", null, "Mini program", null), listOf("weixin", null, "WeChat Team", null),
            listOf("gh_bank", "My bank", "Bank", ""),
        )
        val all = listOf(OfficialAccount("gh_news", "News", "https://n"), OfficialAccount("gh_bank", "My bank", null))
        assertEquals(ListOfficial.Response(all, 2), official().value)
        assertEquals(ListOfficial.Response(all.drop(1), 2), official(ListOfficial.Request(offset = 1, limit = 1)).value)
    }

    @Test fun nothingIsReadyWithoutAnAccountOrItsDatabase() {
        val later = listOf("NOT_READY true")
        FakeDatabase.isOpen = false
        assertEquals(listOf(later, later, later), listOf(friends().log, groups().log, official().log))
        FakeDatabase.isOpen = true
        host.account = null
        assertEquals(listOf(later, later, later), listOf(friends().log, groups().log, official().log))
        assertEquals(emptyList<Any>(), FakeDatabase.asked)
    }
}
