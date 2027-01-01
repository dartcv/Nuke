package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.IntOption
import me.dartcv.nuke.feature.api.PeerListOption
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.isTooEarly
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.Strings
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.ArrayDeque
import kotlin.random.Random

/**
 * Does something once with each new post of the chosen [people], with pauses in between and only [most] times a day. A post counts as
 * done before [act] runs, so that nothing is done twice, whatever happens in between. [title] names it in the feature's records. For
 * features that declare [GetAccount] and [PostReceived].
 */
internal class NewPosts(
    private val scope: FeatureScope,
    private val people: PeerListOption,
    private val most: IntOption,
    private val title: Int,
    private val pauseMs: LongRange,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    /** In the background; null when there is nothing to do with this post. */
    private val act: (PostReceived.Payload) -> CapResult<Unit>?,
) {
    /** The day, how many posts that day had, and their ids with the account before them. */
    private val book = JsonBook(File(scope.folder, "done")) { JSONObject().put(DAY, today()).put(COUNT, Int.MAX_VALUE) }

    /** These two belong to the main thread. */
    private val waiting = ArrayDeque<PostReceived.Payload>()
    private var isBusy = false

    fun start() {
        scope.events.subscribe(PostReceived) { post ->
            if (post.author.id in scope.config[people]) scope.post {
                waiting += post
                next()
            }
        }
    }

    private fun next() {
        if (isBusy || waiting.isEmpty()) return
        isBusy = true
        scope.post(Random.nextLong(pauseMs.first, pauseMs.last)) {
            val post = waiting.remove()
            scope.background {
                try {
                    handle(post)
                } finally {
                    scope.post {
                        isBusy = false
                        next()
                    }
                }
            }
        }
    }

    private fun handle(post: PostReceived.Payload) {
        // The user may have changed something since the post came.
        if (scope.isClosed || post.author.id !in scope.config[people]) return
        val account = (scope.caps.newCall(GetAccount, Unit).execute() as? CapResult.Ok)?.value?.uid ?: return
        val key = "$account ${post.postId}"
        if (!begin(key)) return
        val error = when (val result = act(post)) {
            null -> return undo(key)
            is CapResult.Ok -> null
            is CapResult.Err -> result.error
        }
        if (error?.isTooEarly == true) return undo(key)
        val outcome = if (error == null) Outcome.DONE else if (error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED
        RecordBook(scope.folder).add(Strings.get(title), outcome, error?.message.orEmpty())
    }

    /** False for a post that had its turn, or when the day had enough. */
    private fun begin(key: String): Boolean {
        var isNew = false
        book.change { done ->
            val day = today()
            if (done.optLong(DAY) != day) {
                done.keys().asSequence().toList().filter { it != DAY && it != COUNT && done.optLong(it) < day - KEPT_DAYS }.forEach(done::remove)
                done.put(DAY, day).put(COUNT, 0)
            }
            isNew = !done.has(key) && done.optInt(COUNT) < scope.config[most]
            if (isNew) done.put(key, day).put(COUNT, done.optInt(COUNT) + 1)
        }
        return isNew
    }

    private fun undo(key: String) = book.change {
        it.remove(key)
        it.put(COUNT, maxOf(0, it.optInt(COUNT) - 1))
    }

    private companion object {
        const val DAY = "day"
        const val COUNT = "count"

        /** Older posts are no news and never come. */
        const val KEPT_DAYS = 3
    }
}
