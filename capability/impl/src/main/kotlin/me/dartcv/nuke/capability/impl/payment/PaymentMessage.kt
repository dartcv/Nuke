package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.service.parseXml
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import org.w3c.dom.Element

/** What a message with a red packet, a transfer or a gift says about it; the names are those of its XML. */
internal class PaymentMessage private constructor(private val message: StoredMessage, private val info: Element) {
    val isOwn: Boolean get() = message.isOwn

    /** Empty when it is not there. */
    operator fun get(name: String): String = info.getElementsByTagName(name).item(0)?.textContent?.trim().orEmpty()

    companion object {
        fun find(queries: QueryResults, peer: Peer, msgId: String, type: Int, reply: Reply<*>) = find(queries, peer, msgId, setOf(type), "wcpayinfo", reply)

        /** The message of one of these [types] in the conversation, with what stands in [part]; null after the [reply] was told why there is none. */
        fun find(queries: QueryResults, peer: Peer, msgId: String, types: Set<Int>, part: String, reply: Reply<*>): PaymentMessage? {
            val id = msgId.toLongOrNull()?.takeIf { it != 0L }
            if (id == null) {
                reply.err(ErrorCode.INVALID_ARGUMENT, "That is no id of a message")
                return null
            }
            val message = Members.invoke(queries.method(MessageQueries.ByServerId), null, peer.id, id)?.let(::StoredMessage)
            if (message == null || message.serverId != id || message.talker != peer.id) {
                reply.err(ErrorCode.NOT_FOUND, "That conversation has no such message on this phone")
                return null
            }
            val info = message.takeIf { it.type in types }?.parseXml()?.getElementsByTagName(part)?.item(0) as Element?
            if (info == null) reply.err(ErrorCode.INVALID_ARGUMENT, "That message has another kind of content")
            return info?.let { PaymentMessage(message, it) }
        }
    }
}
