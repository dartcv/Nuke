package me.dartcv.nuke.feature.other

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.steps.StepLike
import me.dartcv.nuke.capability.spec.steps.StepRank
import me.dartcv.nuke.feature.api.FeatureConfig
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.annotation.Stage
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import kotlin.random.Random

/**
 * Likes the steps of friends, once a day and one friend after the other. That the day is done is written down before the first
 * like is sent, so that nothing is sent twice, whatever happens in between.
 */
@Feature(id = "other.like_steps", category = Category.OTHER, stage = Stage.DEFERRED, hotToggle = true)
@Requires(capabilities = [GetAccount::class, StepRank::class, StepLike::class])
object LikeSteps : FeatureEntry {
    /** Of the day, in the phone's time. */
    val hour = intOption(default = 22, range = 0..23)
    val atLeast = intOption(default = 0, range = 0..98_800)
    val most = intOption(default = 50, range = 1..500)

    /** Everybody when it is empty. */
    val only = peerListOption(groups = false)
    val except = peerListOption(groups = false)

    private const val CHECK_EVERY = 10 * 60_000L

    /** Replaced in tests. */
    internal var now: () -> LocalDateTime = LocalDateTime::now

    override fun FeatureScope.install() = post { check() }.let {}

    private fun FeatureScope.check() {
        post(CHECK_EVERY) { check() }
        val time = now()
        if (time.hour < config[hour]) return
        background { startDay(time.toLocalDate().toString()) }
    }

    private fun FeatureScope.startDay(day: String) {
        val done = Done(File(folder, "done"))
        if (done.isOver(day)) return
        val account = account() ?: return
        when (val rank = caps.newCall(StepRank, Unit).execute()) {
            is CapResult.Err -> if (!rank.error.retryable) finish(done, day, 0, Outcome.FAILED, rank.error.message)
            is CapResult.Ok -> {
                // Over before it begins: when WeChat ends in between, the rest of the day stays without likes.
                done.end(day)
                val chosen = chosen(rank.value.entries, config).take(config[most])
                next(Round(account, day, rank.value.rankId, chosen, done), 0)
            }
        }
    }

    private class Round(val account: String, val day: String, val rankId: String, val friends: List<StepRank.Entry>, val done: Done)

    private fun FeatureScope.next(round: Round, liked: Int) {
        if (liked == round.friends.size) return finish(round.done, round.day, liked, Outcome.DONE)
        post(Random.nextLong(3_000, 9_000)) { background { like(round, liked) } }
    }

    private fun FeatureScope.like(round: Round, liked: Int) {
        // The user may have changed something since the last one.
        if (isClosed) return
        val friend = round.friends[liked]
        if (account() != round.account || chosen(listOf(friend), config).isEmpty()) return finish(round.done, round.day, liked, Outcome.DONE)
        when (val result = caps.newCall(StepLike, StepLike.Request(friend.peer, round.rankId)).execute()) {
            is CapResult.Ok -> next(round, liked + 1)
            // Whatever it is, the next friend would meet it too.
            is CapResult.Err -> finish(round.done, round.day, liked, if (result.error.code == ErrorCode.TIMEOUT) Outcome.UNKNOWN else Outcome.FAILED, result.error.message)
        }
    }

    private fun FeatureScope.finish(done: Done, day: String, liked: Int, outcome: Outcome, detail: String = "") {
        done.end(day)
        if (liked > 0 || outcome != Outcome.DONE) RecordBook(folder).add(Strings.get(R.string.feature_other_like_steps_liked, liked), outcome, detail)
    }

    private fun FeatureScope.account(): String? = (caps.newCall(GetAccount, Unit).execute() as? CapResult.Ok)?.value?.uid

    internal fun chosen(entries: List<StepRank.Entry>, config: FeatureConfig): List<StepRank.Entry> {
        val only = config[only].toSet()
        val except = config[except].toSet()
        return entries.filter { it.canLike && it.steps >= config[atLeast] && it.peer.id !in except && (only.isEmpty() || it.peer.id in only) }
    }

    /** The last day that had its likes. */
    private class Done(file: File) {
        private val file = AtomicFile(file)

        /** A file that says something else than a day may have been about this one. */
        fun isOver(day: String): Boolean {
            val last = file.read() ?: return false
            val isDay = try {
                LocalDate.parse(last)
                true
            } catch (_: DateTimeParseException) {
                false
            }
            if (!isDay) end(day)
            return !isDay || last == day
        }

        fun end(day: String) = file.update { day }.let {}
    }
}
