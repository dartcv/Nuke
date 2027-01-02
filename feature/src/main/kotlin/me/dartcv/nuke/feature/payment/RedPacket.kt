package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.RedPacketLink
import me.dartcv.nuke.host.service.StoredMessage

/**
 * A red packet as its message tells of it; [title] is the wish on it, [onlyFor] the wxid of the one who may open it, empty when anybody
 * may, and [localId] the id of the message on this phone. [link] is null for the kinds that have pages of their own.
 */
internal class RedPacket(
    override val peer: Peer, override val sender: String, override val msgId: Long, override val sentAt: Long, override val title: String,
    val kind: OpenRedPackets.Kind, val link: RedPacketLink?, val scene: Int?, val onlyFor: String, val localId: Long,
) : Incoming {
    /** Whether others in a group would like it, too. */
    val isShared: Boolean get() = kind == OpenRedPackets.Kind.GROUP || kind == OpenRedPackets.Kind.OWN

    companion object {
        /** Null for other messages, and for the user's own packets to a friend, whose money is the friend's. */
        fun of(message: StoredMessage): RedPacket? {
            if (message.type != StoredMessage.RED_PACKET || message.serverId == 0L) return null
            val peer = Conversations.peerOf(message.talker) ?: return null
            val info = message.xml?.at("appmsg", "wcpayinfo") ?: return null
            // Requests to split a bill look alike, but lead nowhere.
            val url = info.textAt("nativeurl").ifEmpty { return null }
            val onlyFor = info.textAt("exclusive_recv_username")
            val kind = when {
                message.isOwn -> if (peer.type == PeerType.GROUP) OpenRedPackets.Kind.OWN else return null
                onlyFor.isNotEmpty() -> OpenRedPackets.Kind.EXCLUSIVE
                peer.type == PeerType.GROUP -> OpenRedPackets.Kind.GROUP
                else -> OpenRedPackets.Kind.PRIVATE
            }
            val title = info.textAt("receivertitle").ifEmpty { info.textAt("sendertitle") }
            return RedPacket(
                peer, message.sender ?: message.talker, message.serverId, message.createTime, title,
                kind, RedPacketLink.of(url), info.textAt("sceneid").toIntOrNull(), onlyFor, message.id,
            )
        }
    }
}
