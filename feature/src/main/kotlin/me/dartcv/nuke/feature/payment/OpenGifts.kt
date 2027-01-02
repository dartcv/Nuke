package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.capability.spec.payment.OpenGift
import me.dartcv.nuke.capability.spec.payment.OpenGift.State
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.isListed
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/** Opens the gifts that arrive in groups before somebody else does. Accepting one takes an address, so that is left to the user. */
@Feature(id = "payment.open_gifts", category = Category.PAYMENT, hotToggle = true)
@Requires(queries = [MessageQueries.Insert::class], capabilities = [GetAccount::class, OpenGift::class])
@Optional(capabilities = [AddNote::class])
object OpenGifts : FeatureEntry {
    /** All groups when it is empty. */
    val only = peerListOption()
    val except = peerListOption()
    val draws = boolOption(true)
    val delayMs = intOption(1_500, 0..60_000)
    val randomDelayMs = intOption(1_500, 0..60_000)
    val tellTaken = boolOption(true)

    /** Replaced in tests. */
    internal var now: () -> Long = System::currentTimeMillis

    override fun FeatureScope.install() {
        val rules = Rules(this)
        val taker = Taker(this, rules, now)
        rules.records = taker.records
        after(MessageQueries.Insert) {
            val id = (outcome as? Outcome.Returned)?.value as? Long ?: 0
            if (id > 0) args[0]?.let { Gift.of(StoredMessage(it)) }?.let(taker::arrived)
        }
    }

    private class Rules(private val scope: FeatureScope) : TakerRules<Gift> {
        lateinit var records: RecordBook

        override val delayMs get() = scope.config[OpenGifts.delayMs]
        override val randomDelayMs get() = scope.config[OpenGifts.randomDelayMs]
        override val tellTaken get() = scope.config[OpenGifts.tellTaken]
        override val thanks get() = emptyList<String>()

        override fun isWanted(item: Gift) = scope.isListed(item.peer.id, only, except) && (!item.isDraw || scope.config[draws])

        override fun take(item: Gift): CapResult<Gain?> =
            when (val result = scope.caps.newCall(OpenGift, OpenGift.Request(item.peer, item.msgId.toString())).execute()) {
                is CapResult.Err -> result
                is CapResult.Ok -> CapResult.Ok(gainOf(item, result.value))
            }

        private fun gainOf(item: Gift, answer: OpenGift.Response): Gain? = when (answer.state) {
            State.TAKEN -> {
                if (tellTaken) remind(item)
                Gain(Strings.get(R.string.payment_open_gifts_taken), Strings.get(R.string.payment_open_gifts_taken_toast, item.title))
            }
            State.JOINED -> Gain(Strings.get(R.string.payment_open_gifts_joined), Strings.get(R.string.payment_open_gifts_joined_toast, item.title))
            State.GONE -> null.also { records.add(item.title, RecordBook.Outcome.FAILED, answer.words.ifBlank { Strings.get(R.string.payment_open_red_packets_empty) }) }
            State.TAKEN_BEFORE, State.NOT_FOR_USER -> null
        }

        /** The toast is gone soon, but the gift goes back if the user forgets it. */
        private fun remind(item: Gift) {
            if (!scope.isAvailable(AddNote)) return
            scope.caps.newCall(AddNote, AddNote.Request(item.peer, Strings.get(R.string.payment_open_gifts_note, item.title).take(MAX_NOTE))).enqueue { }
        }
    }

    private const val MAX_NOTE = 500
}

/** A gift in a group as its message tells of it; [title] says what it is. */
internal class Gift(
    override val peer: Peer, override val sender: String, override val msgId: Long, override val sentAt: Long, override val title: String,
    val isDraw: Boolean,
) : Incoming {
    companion object {
        private const val DRAW = "1"
        private const val FOR_ONE = "2"

        /**
         * Null for other messages and wherever there is no need to be fast: for the user's own gifts, for those to one person, also in
         * single chats, and for those that are gone or only WeChat's page opens.
         */
        fun of(message: StoredMessage): Gift? {
            if (message.type !in StoredMessage.GIFTS || message.isOwn || message.serverId == 0L) return null
            val peer = Conversations.peerOf(message.talker)?.takeIf { it.type == PeerType.GROUP } ?: return null
            val info = message.xml?.at("appmsg", "ecsgift") ?: return null
            val gift = info.at("gifts", "gift") ?: return null
            val method = info.textAt("takemethod")
            val isClosed = listOf(info.textAt("disable_receive"), gift.textAt("giftstatus")).all { it.isEmpty() || it == "0" }
            if (info.textAt("subtype") !in listOf("1", "2") || method == FOR_ONE || !isClosed) return null
            val title = gift.textAt("skutitle").ifEmpty { Strings.get(R.string.payment_open_gifts_record) }
            return Gift(peer, message.sender ?: message.talker, message.serverId, message.createTime, title, method == DRAW)
        }
    }
}
