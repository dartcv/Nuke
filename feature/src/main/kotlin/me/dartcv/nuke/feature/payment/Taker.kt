package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.MessageBook
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.isTooEarly
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.feature.common.nicknameOf
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import java.io.File
import java.util.Collections
import kotlin.random.Random

/** A message that brought the user money or a gift to take; [title] names it in the records, and [sender] is the wxid of who sent it. */
internal interface Incoming {
    val peer: Peer
    val sender: String
    val msgId: Long
    val sentAt: Long
    val title: String
}

/** What the user got, as the records and the [toast] say it; [amount] is for the thanks. */
internal class Gain(val record: String, val toast: String, val amount: String = "")

internal fun moneyOf(item: Incoming, fen: Long): Gain {
    val amount = yuan(fen)
    return Gain(Strings.get(R.string.payment_taken, amount), Strings.get(R.string.payment_taken_toast, item.title, amount), amount)
}

/** What a feature that takes something by itself lets the user choose, read anew each time. */
internal interface TakerRules<T> {
    val delayMs: Int
    val randomDelayMs: Int
    val tellTaken: Boolean
    val thanks: List<String>

    fun isWanted(item: T): Boolean

    /** Null when there was nothing to take. Not on the main thread. */
    fun take(item: T): CapResult<Gain?>

    /** Nobody is thanked for what the user sent. */
    fun deservesThanks(item: T): Boolean = true
}

/**
 * Takes things by the rules of docs/07 section 4: one after the other, each once whatever happens, with everything checked again right
 * before. Needs [GetAccount]; thanks need [SendMessage], and a nickname in them what [nicknameOf] does.
 */
internal class Taker<T : Incoming>(private val scope: FeatureScope, private val rules: TakerRules<T>, private val now: () -> Long) {
    private val book = MessageBook(File(scope.folder, "taken"), now)
    private val seen = Collections.synchronizedSet(HashSet<Long>())
    private val thanked = HashMap<String, Long>()
    private var nextAt = 0L

    /** What is due, with what runs now at the front. */
    private val due = ArrayDeque<() -> Unit>()

    val records = RecordBook(scope.folder)

    /** On the thread that stores messages. */
    fun arrived(item: T) {
        if (now() - item.sentAt > DAY_MS || !rules.isWanted(item) || !seen.add(item.msgId)) return
        scope.background { scope.accountNow()?.let { take(item, it, rules.delayMs + random(), rules::isWanted) } }
    }

    /** Whether nothing is known about it yet. Waits for files. */
    fun isOpen(item: T): Boolean = !book.has(item.msgId, item.sentAt)

    fun take(item: T, account: String, delayMs: Long, isWanted: (T) -> Boolean, tries: Int = 1) {
        scope.post(turn(delayMs)) { inTurn { takeNow(item, account, isWanted, tries) } }
    }

    private fun takeNow(item: T, account: String, isWanted: (T) -> Boolean, tries: Int) {
        // The user may have changed something in the meantime.
        if (scope.isClosed || !isWanted(item) || scope.accountNow() != account || !book.add(item.msgId, item.sentAt)) return
        when (val result = rules.take(item)) {
            is CapResult.Ok -> result.value?.let { taken(item, it, account) }
            is CapResult.Err -> {
                if (result.error.isTooEarly) book.forget(item.msgId)
                if (result.error.isTooEarly && tries < TRIES) take(item, account, RETRY_MS, isWanted, tries + 1) else failed(item.title, result.error)
            }
        }
    }

    /** In the background, one [work] after the other: how one ends may decide about the next. Only the one that runs keeps a thread. */
    private fun inTurn(work: () -> Unit) {
        val isFirst = synchronized(due) { due.isEmpty().also { due += work } }
        if (isFirst) runNext()
    }

    private fun runNext() {
        val work = synchronized(due) { due.firstOrNull() } ?: return
        scope.background {
            try {
                work()
            } finally {
                synchronized(due) { due.removeFirst() }
                runNext()
            }
        }
    }

    /** What makes the delays differ. */
    fun random(): Long = Random.nextLong(rules.randomDelayMs + 1L)

    private fun taken(item: T, gain: Gain, account: String) {
        records.add(item.title, Outcome.DONE, gain.record)
        if (rules.tellTaken) scope.ui.toast(gain.toast)
        if (rules.deservesThanks(item)) sendThanks(item, gain.amount, account)
    }

    /** Once a minute in each chat: somebody may send a lot in a row. */
    private fun sendThanks(item: T, amount: String, account: String) {
        val peer = item.peer
        val chosen = rules.thanks.filter(String::isNotBlank).randomOrNull() ?: return
        if (!scope.isAvailable(SendMessage)) return
        synchronized(thanked) {
            if (now() - (thanked[peer.id] ?: 0) < 60_000) return
            thanked[peer.id] = now()
        }
        scope.post(Random.nextLong(2_000, 5_000)) {
            scope.background {
                if (scope.accountNow() != account) return@background
                val text = FIELD.replace(chosen) { field ->
                    when (field.value) {
                        "{amount}" -> amount
                        "{wxid}" -> item.sender
                        else -> scope.nicknameOf(item.sender, peer).orEmpty()
                    }
                }
                val title = Strings.get(R.string.payment_thanks)
                when (val result = scope.caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(text))).execute()) {
                    is CapResult.Ok -> records.add(title, Outcome.DONE, text)
                    is CapResult.Err -> failed(title, result.error)
                }
            }
        }
    }

    private fun failed(title: String, error: CapError) {
        records.add(title, if (error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED, error.message)
    }

    /** How long to wait, so that two are never taken at the same moment. */
    @Synchronized
    private fun turn(delayMs: Long): Long {
        val now = now()
        val at = maxOf(now + delayMs, nextAt)
        nextAt = at + PAUSE_MS
        return at - now
    }

    companion object {
        const val DAY_MS = 24 * 60 * 60_000L
        const val PAUSE_MS = 1_000L
        private const val TRIES = 3
        private const val RETRY_MS = 10_000L

        /** What is filled in where it stands in the thanks. All at once: a nickname may look like one of them. */
        private val FIELD = Regex("\\{(amount|nickname|wxid)\\}")
    }
}
