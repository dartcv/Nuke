package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.moments.PublishPost
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.Limit
import me.dartcv.nuke.feature.common.MINUTE_MS
import me.dartcv.nuke.feature.common.Quota
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.feature.common.namesIn
import me.dartcv.nuke.feature.common.repeatedly
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Sends texts to conversations and to Moments at times that the user has set, once, daily or weekly, as long as WeChat runs then. */
@Feature(id = "automation.scheduled", category = Category.AUTOMATION, hotToggle = true)
@Requires(capabilities = [GetAccount::class, SendMessage::class, ListFriends::class, ListGroups::class, ListGroupMembers::class])
@Optional(capabilities = [PublishPost::class])
object Scheduled : FeatureEntry {
    val addMessage = actionOption()
    val addPost = actionOption()
    val planned = actionOption()

    /** For how long something is still sent after its time, for example when WeChat was not running. */
    val lateMinutes = intOption(30, 1..720)

    /** Replaced in tests. */
    internal var now: () -> LocalDateTime = LocalDateTime::now

    private const val MOST_PLANNED = 50
    private const val MOST_PER_DAY = 100
    private const val MAX_TEXT = 2000

    override fun FeatureScope.install() {
        val plan = Plan(File(folder, "plan.json"))
        val sender = Sender(this, plan)
        repeatedly(10_000) { sender.sendNext() }
        onTap(addMessage) { askText(plan, R.string.option_automation_scheduled_add_message_title, PeerChoice()) }
        onTap(addPost) {
            if (isAvailable(PublishPost)) askText(plan, R.string.option_automation_scheduled_add_post_title, null) else ui.toast(R.string.feature_automation_scheduled_no_moments)
        }
        onTap(planned) { background { plan.all().let { all -> all.map { describe(it) to it } }.let { post { show(plan, it) } } } }
    }

    private fun FeatureScope.askText(plan: Plan, title: Int, peers: PeerChoice?) {
        ui.dialog {
            DialogContent(
                Strings.get(title), input = TextInput(Strings.get(R.string.feature_automation_scheduled_text), maxLength = MAX_TEXT, lines = 4), peers = peers,
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_automation_scheduled_next), isMain = true) { askTime(plan, title, this.peers.firstOrNull().orEmpty(), typed) },
                ),
            )
        }
    }

    private fun FeatureScope.askTime(plan: Plan, title: Int, peer: String, text: String, typed: String = now().plusHours(1).format(Plan.TIME)) {
        ui.dialog {
            DialogContent(
                Strings.get(title), Strings.get(R.string.feature_automation_scheduled_when), Repeat.entries.map(::nameOf), limit = 1,
                input = TextInput(Strings.get(R.string.feature_automation_scheduled_time), typed, maxLength = 20),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_automation_scheduled_save), isMain = true) { chosen ->
                        val at = Plan.parseTime(this.typed, now())
                        if (at == null) {
                            ui.toast(R.string.feature_automation_scheduled_no_time)
                            askTime(plan, title, peer, text, this.typed)
                        } else {
                            background { save(plan, peer, text, at, Repeat.entries[chosen.single()]) }
                        }
                    },
                ),
            )
        }
    }

    private fun FeatureScope.save(plan: Plan, peer: String, text: String, at: LocalDateTime, repeat: Repeat) {
        val account = accountNow() ?: return ui.toast(R.string.feature_automation_scheduled_no_account)
        if (plan.all().size >= MOST_PLANNED) return ui.toast(R.string.feature_automation_scheduled_full, MOST_PLANNED)
        plan.add(account, peer, text, at, repeat)
        ui.toast(R.string.feature_automation_scheduled_saved, at.format(Plan.TIME))
    }

    private fun FeatureScope.show(plan: Plan, entries: List<Pair<String, Planned>>) {
        if (entries.isEmpty()) return ui.toast(R.string.feature_automation_scheduled_none)
        ui.dialog {
            DialogContent(
                Strings.get(R.string.option_automation_scheduled_planned_title), Strings.get(R.string.feature_automation_scheduled_tap), entries.map { it.first },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = { i ->
                    val (text, entry) = entries[i]
                    confirm(Strings.get(R.string.feature_automation_scheduled_delete), text) { background { plan.remove(entry.id) } }
                },
            )
        }
    }

    private fun FeatureScope.describe(it: Planned): String =
        "${it.at.format(Plan.TIME)} ${nameOf(it.repeat)}\n${targetOf(it)}: ${it.text.take(60)}"

    private fun nameOf(repeat: Repeat) = Strings.get(
        when (repeat) {
            Repeat.ONCE -> R.string.feature_automation_scheduled_once
            Repeat.DAILY -> R.string.feature_automation_scheduled_daily
            Repeat.WORKDAYS -> R.string.feature_automation_scheduled_workdays
            Repeat.WEEKLY -> R.string.feature_automation_scheduled_weekly
        },
    )

    private fun FeatureScope.targetOf(planned: Planned): String {
        if (planned.peer.isEmpty()) return Strings.get(R.string.feature_automation_scheduled_moments)
        return Conversations.peerOf(planned.peer)?.let { namesIn(it)[it.id] } ?: planned.peer
    }

    /** Sends what is due, one at a time. */
    private class Sender(private val scope: FeatureScope, private val plan: Plan) {
        private val quota = Quota(File(scope.folder, "quota.json"))
        private val records = RecordBook(scope.folder)

        /** Returns how many ms to wait. */
        fun sendNext(): Long {
            val now = now()
            val first = plan.all().filter { it.at <= now }.ifEmpty { return untilNext(now) }
            val account = scope.accountNow() ?: return MINUTE_MS
            // What another account has planned waits for that one.
            val due = first.firstOrNull { it.account == account } ?: return untilNext(now)
            val isLate = due.at < now.minusMinutes(scope.config[lateMinutes].toLong())
            if (scope.isClosed || !plan.take(due, now)) return PAUSE_MS.random()
            val target = scope.targetOf(due)
            when {
                isLate -> records.add(target, Outcome.FAILED, Strings.get(R.string.feature_automation_scheduled_late, due.at.format(Plan.TIME)))
                !quota.take(Limit("all", MOST_PER_DAY, Limit.DAY_MS)) -> records.add(target, Outcome.FAILED, Strings.get(R.string.feature_automation_scheduled_enough))
                else -> send(due, target)
            }
            return PAUSE_MS.random()
        }

        private fun send(due: Planned, target: String) {
            val text = Element.Text(due.text)
            val call = if (due.peer.isEmpty()) {
                scope.caps.newCall(PublishPost, PublishPost.Request(text))
            } else {
                scope.caps.newCall(SendMessage, SendMessage.Request(checkNotNull(Conversations.peerOf(due.peer)) { "This is no conversation" }, text))
            }
            // Should the process end right now, the history shows it.
            val record = records.add(target, Outcome.UNKNOWN, due.text)
            when (val result = call.execute()) {
                is CapResult.Ok -> records.finish(record, Outcome.DONE, due.text)
                is CapResult.Err -> records.finish(record, if (result.error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED, result.error.message)
            }
        }

        private fun untilNext(now: LocalDateTime): Long = plan.all().firstOrNull { it.at > now }?.let { ChronoUnit.MILLIS.between(now, it.at) + (0L..JITTER_MS).random() } ?: MINUTE_MS

        private companion object {
            val PAUSE_MS = 5_000L..15_000L
            const val JITTER_MS = 5_000L
        }
    }
}
