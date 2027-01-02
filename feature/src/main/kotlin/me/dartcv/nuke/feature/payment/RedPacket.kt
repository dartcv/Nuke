package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.StoredMessage

/** A red packet as its message tells of it; [title] is the wish on it. */
internal class RedPacket(
    override val peer: Peer, override val sender: String, override val msgId: Long, override val sentAt: Long, override val title: String,
    val kind: OpenRedPackets.Kind,
) : Incoming {
    companion object {
        /** Null for other messages, and for the user's own packets to a friend, whose money is the friend's. */
        fun of(message: StoredMessage): RedPacket? {
            if (message.type != StoredMessage.RED_PACKET || message.serverId == 0L) return null
            val peer = Conversations.peerOf(message.talker) ?: return null
            val info = message.xml?.at("appmsg", "wcpayinfo") ?: return null
            // Requests to split a bill look alike, but lead nowhere.
            if (info.textAt("nativeurl").isEmpty()) return null
            val kind = when {
                message.isOwn -> if (peer.type == PeerType.GROUP) OpenRedPackets.Kind.OWN else return null
                info.textAt("exclusive_recv_username").isNotEmpty() -> OpenRedPackets.Kind.EXCLUSIVE
                peer.type == PeerType.GROUP -> OpenRedPackets.Kind.GROUP
                else -> OpenRedPackets.Kind.PRIVATE
            }
            val title = info.textAt("receivertitle").ifEmpty { info.textAt("sendertitle") }
            return RedPacket(peer, message.sender ?: message.talker, message.serverId, message.createTime, title, kind)
        }
    }
}
