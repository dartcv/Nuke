package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Group
import me.dartcv.nuke.capability.model.OfficialAccount
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.host.service.HostDatabase

/**
 * Reads the friends, groups and official accounts of the account by the rules of WeChat's own lists, sorted by name as in its
 * address book. All are null while the account has no database. For a worker: some people have thousands of contacts.
 */
internal class ContactReader(private val database: HostDatabase) {
    /** [account] itself is in the table, but it is nobody's friend. */
    fun friends(account: String): List<Friend>? = database.select(FRIENDS) { row ->
        val id = row.getString(0)
        val nickname = row.getString(2).orEmpty()
        val peer = Conversations.peerOf(id)?.takeIf { it.type == PeerType.FRIEND && id != account }
        peer?.let { Friend(it, firstOf(row.getString(1), nickname, id), nickname, row.getString(3)?.ifBlank { null }) }
    }?.filterNotNull()

    /** The groups that [account] is in; WeChat keeps the others too. */
    fun groups(account: String): List<Group>? = database.select(GROUPS, account) { row ->
        val id = row.getString(0)
        Group(Peer(PeerType.GROUP, id), firstOf(row.getString(1), row.getString(2), row.getString(3), id), row.getString(4)?.ifBlank { null })
    }

    /** The official accounts that the user follows. */
    fun officialAccounts(): List<OfficialAccount>? = database.select(OFFICIAL) { row ->
        val id = row.getString(0)
        if (Conversations.isOfficial(id)) OfficialAccount(id, firstOf(row.getString(1), row.getString(2), id), row.getString(3)?.ifBlank { null }) else null
    }?.filterNotNull()

    /** Whether the user has this friend or group; null like the others. */
    fun knows(peer: Peer, account: String): Boolean? = when (peer.type) {
        PeerType.FRIEND -> friends(account)?.any { it.peer == peer }
        PeerType.GROUP -> groups(account)?.any { it.peer == peer }
    }

    private fun firstOf(vararg names: String?): String = names.first { !it.isNullOrBlank() }!!

    private companion object {
        /** WeChat keeps the romanized names of the user's own name for somebody and of the nickname. */
        const val BY_NAME = "case when length(r.conRemarkPYFull) > 0 then upper(r.conRemarkPYFull) else upper(r.quanPin) end, upper(r.nickname)"

        /**
         * Of type, 1 is somebody in the address book, 8 blocked and 32 hidden; of verifyFlag, 8 is an official account. WeChat asks for
         * the last two conditions only outside of WeCom.
         */
        const val FRIENDS = "select r.username, r.conRemark, r.nickname, i.reserved2 " +
            "from rcontact r left join img_flag i on i.username = r.username " +
            "where r.type & 1 != 0 and r.type & 8 = 0 and r.type & 32 = 0 " +
            "and (r.username like '%@openim' or r.verifyFlag & 8 = 0 and r.deleteFlag = 0) " +
            "order by r.showHead, $BY_NAME, r.username"

        /** The conditions are those of WeChat's own list. */
        const val OFFICIAL = "select r.username, r.conRemark, r.nickname, i.reserved2 " +
            "from rcontact r left join img_flag i on i.username = r.username " +
            "where r.type & 1 != 0 and r.verifyFlag & 8 != 0 " +
            "order by $BY_NAME, r.username"

        /** The members are separated by semicolons. Of chatroomStatus, 2 is a group that its owner has closed. */
        const val GROUPS = "select c.chatroomname, r.conRemark, r.nickname, c.displayname, i.reserved2 " +
            "from chatroom c left join rcontact r on r.username = c.chatroomname left join img_flag i on i.username = c.chatroomname " +
            "where instr(';' || c.memberlist || ';', ';' || ? || ';') > 0 and c.chatroomStatus & 2 = 0 " +
            "order by $BY_NAME, c.chatroomname"
    }
}
