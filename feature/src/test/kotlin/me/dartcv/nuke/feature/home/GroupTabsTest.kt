package me.dartcv.nuke.feature.home

import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.PeerGroup
import me.dartcv.nuke.feature.home.FakeConversations.Entry
import me.dartcv.nuke.feature.home.FakeConversations.load
import me.dartcv.nuke.feature.home.GroupTabs.Kind
import me.dartcv.nuke.feature.home.GroupTabs.Tab
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupTabsTest {
    private val ids = listOf("message_fold", "wxid_a", "1@chatroom", "gh_news", "officialaccounts", "conversationboxservice", "filehelper")

    private fun Tab.of() = ids.filter { id -> has(id) { id == "gh_news" } }

    @Test fun eachTabHasItsConversations() {
        assertEquals(ids, Tab("All").of())
        assertEquals(listOf("message_fold", "gh_news"), Tab("", Kind.UNREAD).of())
        assertEquals(listOf("message_fold", "1@chatroom", "conversationboxservice"), Tab("", Kind.GROUPS).of())
        assertEquals(listOf("message_fold", "wxid_a"), Tab("", Kind.FRIENDS).of())
        assertEquals(listOf("message_fold", "gh_news", "officialaccounts"), Tab("", Kind.OFFICIAL).of())
        assertEquals(listOf("message_fold", "filehelper"), Tab("", peers = setOf("filehelper", "wxid_x")).of())
    }

    @Test fun countsWhatIsNotMuted() {
        fun chat(id: String, unread: Int, isMuted: Boolean = false) = Conversation(Conversations.peerOf(id)!!, id, unread, false, isMuted, 0)
        val all = listOf(chat("wxid_a", 2), chat("wxid_b", 5, isMuted = true), chat("1@chatroom", 3), chat("wxid_c", 0))
        assertEquals(listOf(5, 2, 3), listOf(Kind.UNREAD, Kind.FRIENDS, Kind.GROUPS).map { Tab("", it).unreadIn(all) })
        assertEquals("the main screen has that number", 0, Tab("All").unreadIn(all))
    }

    private val scope = FakeScope(FakeConversations.queries + ConversationMenuStandIn().results).apply { showsDialogs = true }

    @Test fun aTabShowsItsConversationsAlone() {
        scope.values[GroupTabs.kinds] = setOf(Kind.UNREAD)
        val home = GroupTabs.Home(scope)
        with(GroupTabs) { scope.show(home) }
        val entries = listOf(Entry("wxid_a"), Entry("wxid_b", unread = 2), Entry("1@chatroom"))
        assertEquals(listOf("wxid_a", "wxid_b", "1@chatroom"), scope.load(entries))
        home.select(home.tabs.single { it.kind == Kind.UNREAD })
        assertEquals(listOf("wxid_b"), scope.load(entries))
    }

    @Test fun aTabCanBeTheOnlyPlace() {
        scope.values[GroupTabs.own] = listOf(PeerGroup("Work", listOf("1@chatroom")))
        scope.values[GroupTabs.apart] = true
        scope.install(GroupTabs)
        assertEquals(ids - "1@chatroom", scope.load(*ids.toTypedArray()))
        scope.change(GroupTabs.apart, false)
        assertEquals(ids, scope.load(*ids.toTypedArray()))
    }

    @Test fun aChatMovesInAndOut() {
        val groups = listOf(PeerGroup("Work", listOf("a")), PeerGroup("Full", List(200) { "$it" }))
        assertEquals(listOf("a", "b"), GroupTabs.moved(groups, 0, "b")!![0].peers)
        assertEquals("no tab without chats", listOf(groups[1]), GroupTabs.moved(groups, 0, "a"))
        assertEquals(null, GroupTabs.moved(groups, 1, "b"))
        assertEquals(199, GroupTabs.moved(groups, 1, "7")!![1].peers.size)
    }

    @Test fun beginsWithAllOfThem() {
        scope.values[GroupTabs.kinds] = setOf(Kind.FRIENDS, Kind.UNREAD)
        scope.values[GroupTabs.own] = listOf(PeerGroup("Work", listOf("1@chatroom")))
        scope.install(GroupTabs)
        assertEquals(ids, scope.load(*ids.toTypedArray()))
        assertEquals(listOf(null, Kind.UNREAD, Kind.FRIENDS, null), with(GroupTabs) { scope.tabs() }.map { it.kind })
    }
}
