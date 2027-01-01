package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.AcceptRequest
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.Limit
import me.dartcv.nuke.feature.common.Quota
import me.dartcv.nuke.feature.common.ServerMessages
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.host.service.parseXml
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import kotlin.random.Random

/**
 * Accepts people who ask to be the user's friend, after docs/07 section 4: only what comes while this is on, each request once, with a
 * pause before it and a few a day. Nobody is accepted of whom WeChat warns.
 */
@Feature(id = "contacts.accept_requests", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [MessageQueries.Receive::class, MessageQueries.Received::class],
    capabilities = [GetAccount::class, AcceptRequest::class, SetRemark::class],
)
object AcceptRequests : FeatureEntry {
    /** One of them has to be in the request. */
    val words = stringListOption(20)

    /** Also those without a word; otherwise nobody is accepted while there are no words. */
    val everybody = boolOption()
    val most = intOption(20, 1..100)

    /** The user's name for the new friend; none when empty. */
    val remark = stringOption("", 100)

    private const val REQUEST = 37

    /** In the request: that the other one waits for the user, not that the user was accepted. */
    private const val ASKS = "2"
    private val PAUSE_MS = 5_000L..30_000L

    /** What the server makes of the request takes a moment to get here. */
    private const val SYNC_MS = 10_000L
    private const val TRIES = 6

    internal class Asking(val peer: Peer, val name: String, val text: String)

    override fun FeatureScope.install() {
        val message = queries.field(MessageQueries.Received)
        val messages = ServerMessages(message.type)
        val accepting = Accepting(this)
        after(MessageQueries.Receive) {
            val received = message.get(args[0]) ?: return@after
            if (messages.type(received) != REQUEST) return@after
            askingOf(messages.content(received))?.takeIf { isWanted(it) }?.let(accepting::add)
        }
    }

    internal fun askingOf(content: String): Asking? {
        val request = parseXml(content)?.takeIf { it.tagName == "msg" && it.getAttribute("opcode") == ASKS } ?: return null
        if (request.at("Antispam")?.getAttribute("isSuspiciousUser") == "1") return null
        val peer = Conversations.peerOf(request.getAttribute("fromusername"))?.takeIf { it.type == PeerType.FRIEND } ?: return null
        return Asking(peer, request.getAttribute("fromnickname"), request.getAttribute("content"))
    }

    private fun FeatureScope.isWanted(asking: Asking): Boolean =
        config[everybody] || config[words].any { it.isNotBlank() && asking.text.contains(it.trim(), ignoreCase = true) }

    private class Accepting(private val scope: FeatureScope) {
        private val quota = Quota(File(scope.folder, "quota.json"))
        private val records = RecordBook(scope.folder)
        private var nextAt = 0L

        fun add(asking: Asking) = scope.background {
            val account = scope.accountNow() ?: return@background
            scope.post(turn()) { scope.background { accept(asking, account) } }
        }

        @Synchronized
        private fun turn(): Long {
            val now = System.currentTimeMillis()
            nextAt = maxOf(now, nextAt) + Random.nextLong(PAUSE_MS.first, PAUSE_MS.last)
            return nextAt - now
        }

        private fun accept(asking: Asking, account: String) {
            // The user may have changed something in the meantime.
            if (scope.isClosed || !with(AcceptRequests) { scope.isWanted(asking) } || scope.accountNow() != account) return
            // Somebody who asks again on the same day has to wait for the user.
            if (!quota.take(Limit("all", scope.config[most], Limit.DAY_MS), Limit(asking.peer.id, 1, Limit.DAY_MS))) return
            when (val result = scope.caps.newCall(AcceptRequest, AcceptRequest.Request(asking.peer)).execute()) {
                is CapResult.Err -> note(asking, result.error)
                is CapResult.Ok -> {
                    note(asking, null)
                    remarkOf(scope.config[remark], asking.name, System.currentTimeMillis())?.let { name(asking, it, account, 1) }
                }
            }
        }

        private fun name(asking: Asking, name: String, account: String, tries: Int): Unit = scope.post(SYNC_MS) {
            scope.background {
                if (scope.isClosed || scope.accountNow() != account) return@background
                val result = scope.caps.newCall(SetRemark, SetRemark.Request(asking.peer, name)).execute()
                if (result is CapResult.Err && !result.error.isUncertain && tries < TRIES) name(asking, name, account, tries + 1)
            }
        }.let {}

        private fun note(asking: Asking, error: CapError?) {
            val outcome = if (error == null) Outcome.DONE else if (error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED
            records.add(asking.name.ifBlank { asking.peer.id }, outcome, error?.message ?: asking.text)
        }
    }
}
