package me.dartcv.nuke.capability

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationsTest {
    @Test fun groups() {
        for (id in listOf("12345678@chatroom", "10000000000000001@im.chatroom")) assertEquals(Peer(PeerType.GROUP, id), Conversations.peerOf(id))
        assertEquals(listOf(true, true, false, false), listOf("1@chatroom", "1@im.chatroom", "wxid_a", "chatroom").map(Conversations::isGroup))
    }

    @Test fun people() {
        for (id in listOf("wxid_a1", "old-name_1", "25984980000000001@openim")) assertEquals(Peer(PeerType.FRIEND, id), Conversations.peerOf(id))
    }

    @Test fun officialAccounts() {
        val ids = listOf("gh_0123456789ab", "gh_0123456789ab@app", "wxid_gh_1", "1@chatroom", "")
        assertEquals(listOf(true, false, false, false, false), ids.map(Conversations::isOfficial))
    }

    @Test fun neitherOfThem() {
        for (id in listOf("", "gh_0123456789ab", "filehelper", "weixin", "gh_0123456789ab@app", "1@kefu.openim", "a@stranger", "b@qqim")) {
            assertNull(id, Conversations.peerOf(id))
        }
    }
}
