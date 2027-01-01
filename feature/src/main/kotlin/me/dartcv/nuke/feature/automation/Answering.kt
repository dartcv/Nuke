package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.Limit
import me.dartcv.nuke.feature.common.MessageBook
import me.dartcv.nuke.feature.common.Quota
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.feature.common.namesIn
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

/** What a feature that answers messages by itself lets the user choose, read anew each time. */
internal interface AnswerRules {
    /** In ms; each answer waits some time out of it. */
    val pause: LongRange

    /** Answers in one conversation; what ends a talk with somebody else's automatic answers. */
    val perHour: Int

    /** Answers in all conversations. */
    val perDay: Int

    /** In groups only what calls the user by name. */
    val onlyMentions: Boolean

    /** Whether the user has chosen the conversation and there can be an answer. Must be quick. */
    fun isWanted(message: MessageReceived.Payload): Boolean

    /** In the background, where it may wait for a server; null for no answer. What goes wrong has a message for the history. */
    @Throws(IOException::class)
    fun answer(message: MessageReceived.Payload): String?
}

/**
 * Answers messages by docs/07 section 4: each once, whatever happens, after a pause, with a limit for the hour and the day, and with
 * everything checked again right before. Needs [GetAccount], [SendMessage], [ListFriends], [ListGroups] and [ListGroupMembers].
 */
internal class Answering(private val scope: FeatureScope, private val rules: AnswerRules, private val now: () -> Long = System::currentTimeMillis) {
    private val done = MessageBook(File(scope.folder, "answered"), now)
    private val quota = Quota(File(scope.folder, "quota.json"), now)
    private val records = RecordBook(scope.folder)

    /** The conversations that wait for an answer. What comes there meanwhile gets the same one. */
    private val waiting = Collections.synchronizedSet(HashSet<String>())
    private val isBusy = AtomicBoolean()

    /** Called for each message of others; official accounts and the user's own are not among them. */
    fun arrived(message: MessageReceived.Payload) {
        if (!rules.isWanted(message)) return
        scope.background {
            val account = scope.accountNow() ?: return@background
            if (message.senderUid == account || rules.onlyMentions && message.peer.type == PeerType.GROUP && !scope.isMentioned(message, account)) return@background
            if (!waiting.add(message.peer.id)) return@background
            answerLater(message, account, rules.pause.random())
        }
    }

    /** One at a time, so that slow answers do not take all the threads that the features share. */
    private fun answerLater(message: MessageReceived.Payload, account: String, delayMs: Long) {
        scope.post(delayMs) {
            scope.background {
                if (!isBusy.compareAndSet(false, true)) return@background answerLater(message, account, RETRY_MS)
                try {
                    answer(message, account)
                } finally {
                    isBusy.set(false)
                    waiting -= message.peer.id
                }
            }
        }
    }

    private fun answer(message: MessageReceived.Payload, account: String) {
        val peer = message.peer
        if (!isOpen(message, account) || !done.add(message.msgId.toLong(), message.time * 1000)) return
        val limits = arrayOf(Limit(peer.id, rules.perHour, Limit.HOUR_MS), Limit("all", rules.perDay, Limit.DAY_MS))
        if (!quota.take(*limits)) return
        val text = try {
            rules.answer(message) ?: return
        } catch (e: IOException) {
            records.add(nameOf(peer), Outcome.FAILED, e.message.orEmpty())
            return
        }
        // The answer may have taken a while.
        if (!isOpen(message, account)) return
        when (val result = scope.caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(text))).execute()) {
            is CapResult.Ok -> records.add(nameOf(peer), Outcome.DONE, text)
            is CapResult.Err -> records.add(nameOf(peer), if (result.error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED, result.error.message)
        }
    }

    /** The user may have changed something in the meantime. */
    private fun isOpen(message: MessageReceived.Payload, account: String) = !scope.isClosed && rules.isWanted(message) && scope.accountNow() == account

    private fun nameOf(peer: Peer): String = scope.namesIn(peer)[peer.id] ?: peer.id

    private companion object {
        const val RETRY_MS = 3_000L
    }
}

/** Whether a message in a group calls [account] by one of the names that it has there. Not on the main thread; needs [GetAccount] and [ListGroupMembers]. */
internal fun FeatureScope.isMentioned(message: MessageReceived.Payload, account: String): Boolean {
    val text = (message.content as? Element.Text)?.text?.takeIf { '@' in it } ?: return false
    val own = (caps.newCall(ListGroupMembers, ListGroupMembers.Request(message.peer.id)).execute() as? CapResult.Ok)?.value?.members?.firstOrNull { it.id == account }
    val nickname = (caps.newCall(GetAccount, Unit).execute() as? CapResult.Ok)?.value?.nickname
    return listOfNotNull(own?.nickname, own?.name, nickname).any { it.isNotEmpty() && mentions(text, it) }
}

/** WeChat puts a narrow space of its own behind a name; whoever types the name by hand puts an ordinary one there, or nothing at the end. */
internal fun mentions(text: String, name: String): Boolean {
    val called = "@$name"
    return generateSequence(text.indexOf(called)) { text.indexOf(called, it + 1) }.takeWhile { it >= 0 }
        .any { at -> text.getOrNull(at + called.length).let { it == null || it.isWhitespace() } }
}
