package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.State
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.api.timeOption
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.common.isListed
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostDatabase
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome as HookOutcome
import java.time.LocalTime

/** Opens the red packets that arrive in chats, and on demand those of the last day that are still closed. */
@Feature(id = "payment.open_red_packets", category = Category.PAYMENT, hotToggle = true)
@Requires(
    queries = [
        MessageQueries.Insert::class, MessageQueries.Update::class, MessageQueries.ByServerId::class,
        AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
    ],
    capabilities = [GetAccount::class, OpenRedPacket::class],
)
@Optional(capabilities = [SendMessage::class, ListFriends::class, ListGroupMembers::class])
object OpenRedPackets : FeatureEntry {
    /** EXCLUSIVE are those in a group that only one member may open. */
    enum class Kind { GROUP, PRIVATE, EXCLUSIVE, OWN }

    val kinds = enumSetOption(Kind.GROUP, Kind.PRIVATE, Kind.EXCLUSIVE)

    /** All conversations when it is empty. */
    val only = peerListOption()
    val except = peerListOption()
    val skippedWords = stringListOption()
    val delayMs = intOption(1_500, 0..60_000)
    val randomDelayMs = intOption(1_500, 0..60_000)
    val quietHours = boolOption(false)
    val quietFrom = timeOption(23)
    val quietTo = timeOption(7)
    val tellTaken = boolOption(true)

    /** One of them is sent; without any there are no thanks. */
    val thanks = stringListOption(20)
    val openOlder = actionOption()

    /** Replaced in tests. */
    internal var now: () -> Long = System::currentTimeMillis
    internal var time: () -> LocalTime = LocalTime::now

    override fun FeatureScope.install() {
        val rules = Rules(this)
        val taker = Taker(this, rules, now)
        rules.records = taker.records
        val arrived = { message: Any -> RedPacket.of(StoredMessage(message))?.let(taker::arrived) }
        after(MessageQueries.Insert) {
            val id = (outcome as? HookOutcome.Returned)?.value as? Long ?: 0
            if (id > 0) args[0]?.let(arrived)
        }
        // The user's own get their id from the server only after they were stored.
        after(MessageQueries.Update) { args[1]?.takeIf { StoredMessage(it).isOwn }?.let(arrived) }
        onTap(openOlder) { background { offerOlder(taker, rules) } }
    }

    private class Rules(private val scope: FeatureScope) : TakerRules<RedPacket> {
        lateinit var records: RecordBook

        override val delayMs get() = scope.config[OpenRedPackets.delayMs]
        override val randomDelayMs get() = scope.config[OpenRedPackets.randomDelayMs]
        override val tellTaken get() = scope.config[OpenRedPackets.tellTaken]
        override val thanks get() = scope.config[OpenRedPackets.thanks]

        override fun isWanted(item: RedPacket): Boolean = !isQuiet() && isChosen(item)

        fun isChosen(packet: RedPacket): Boolean = with(scope) {
            packet.kind in config[kinds] && isListed(packet.peer.id, only, except) &&
                config[skippedWords].none { it.isNotBlank() && packet.title.contains(it.trim(), ignoreCase = true) }
        }

        private fun isQuiet(): Boolean = scope.config[quietHours] && isWithin(time().toSecondOfDay() / 60, scope.config[quietFrom], scope.config[quietTo])

        override fun take(item: RedPacket): CapResult<Gain?> =
            when (val result = scope.caps.newCall(OpenRedPacket, OpenRedPacket.Request(item.peer, item.msgId.toString())).execute()) {
                is CapResult.Err -> result
                is CapResult.Ok -> {
                    if (result.value.state == State.EMPTY) records.add(item.title, Outcome.FAILED, Strings.get(R.string.payment_open_red_packets_empty))
                    CapResult.Ok(result.value.amount.takeIf { result.value.state == State.TAKEN }?.let { moneyOf(item, it) })
                }
            }

        override fun deservesThanks(item: RedPacket) = item.kind != Kind.OWN
    }

    /** Also in the quiet hours, since the user asks for it. */
    private fun FeatureScope.offerOlder(taker: Taker<RedPacket>, rules: Rules) {
        val account = accountNow()
        val packets = if (account == null) emptyList() else older().filter { rules.isChosen(it) && taker.isOpen(it) }
        if (account == null || packets.isEmpty()) return ui.toast(R.string.payment_open_red_packets_none)
        post {
            confirm(Strings.get(R.string.feature_payment_open_red_packets_title), Strings.get(R.string.payment_open_red_packets_question, packets.size)) {
                for (packet in packets) taker.take(packet, account, Taker.PAUSE_MS + taker.random(), rules::isChosen)
            }
        }
    }

    private fun FeatureScope.older(): List<RedPacket> {
        val database = HostDatabase(queries.method(AccountQueries.Storages), queries.field(AccountQueries.Database), queries.method(AccountQueries.Select))
        val rows = database.select(
            "SELECT talker, msgSvrId FROM message WHERE type = ? AND createTime > ? ORDER BY createTime",
            StoredMessage.RED_PACKET.toString(), (now() - Taker.DAY_MS).toString(),
        ) { it.getString(0) to it.getLong(1) }.orEmpty()
        val find = queries.method(MessageQueries.ByServerId)
        return rows.mapNotNull { (talker, id) -> Members.invoke(find, null, talker, id)?.let { RedPacket.of(StoredMessage(it)) } }
    }

    /** Minutes of the day; the time may go past midnight. */
    internal fun isWithin(minute: Int, from: Int, to: Int): Boolean = if (from <= to) minute in from until to else minute >= from || minute < to
}
