package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer.State
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.isListed
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/** Accepts the transfers that arrive in chats. Whether the user is the one who gets the money, the capability makes sure of. */
@Feature(id = "payment.accept_transfers", category = Category.PAYMENT, hotToggle = true)
@Requires(queries = [MessageQueries.Insert::class], capabilities = [GetAccount::class, AcceptTransfer::class])
@Optional(capabilities = [SendMessage::class, ListFriends::class, ListGroupMembers::class])
object AcceptTransfers : FeatureEntry {
    /** All conversations when it is empty. */
    val only = peerListOption()
    val except = peerListOption()
    val delayMs = intOption(3_000, 0..60_000)
    val randomDelayMs = intOption(3_000, 0..60_000)
    val tellTaken = boolOption(true)

    /** One of them is sent; without any there are no thanks. */
    val thanks = stringListOption(20)

    /** Replaced in tests. */
    internal var now: () -> Long = System::currentTimeMillis

    private class Transfer(override val peer: Peer, override val sender: String, override val msgId: Long, override val sentAt: Long) : Incoming {
        override val title: String get() = Strings.get(R.string.payment_accept_transfers_record)
    }

    override fun FeatureScope.install() {
        val taker = Taker(this, Rules(this), now)
        after(MessageQueries.Insert) {
            val id = (outcome as? Outcome.Returned)?.value as? Long ?: 0
            if (id > 0) args[0]?.let { transferOf(StoredMessage(it)) }?.let(taker::arrived)
        }
    }

    /** Null for other messages, among them those that tell what became of a transfer. */
    private fun transferOf(message: StoredMessage): Transfer? {
        if (message.type != StoredMessage.TRANSFER || message.isOwn || message.serverId == 0L) return null
        val kind = message.xml?.at("appmsg", "wcpayinfo")?.textAt("paysubtype")
        if (kind != "1" && kind != "7") return null
        return Conversations.peerOf(message.talker)?.let { Transfer(it, message.sender ?: message.talker, message.serverId, message.createTime) }
    }

    private class Rules(private val scope: FeatureScope) : TakerRules<Transfer> {
        override val delayMs get() = scope.config[AcceptTransfers.delayMs]
        override val randomDelayMs get() = scope.config[AcceptTransfers.randomDelayMs]
        override val tellTaken get() = scope.config[AcceptTransfers.tellTaken]
        override val thanks get() = scope.config[AcceptTransfers.thanks]

        override fun isWanted(item: Transfer) = scope.isListed(item.peer.id, only, except)

        override fun take(item: Transfer): CapResult<Gain?> =
            when (val result = scope.caps.newCall(AcceptTransfer, AcceptTransfer.Request(item.peer, item.msgId.toString())).execute()) {
                is CapResult.Err -> result
                is CapResult.Ok -> CapResult.Ok(result.value.amount.takeIf { result.value.state == State.ACCEPTED }?.let { moneyOf(item, it) })
            }
    }
}
