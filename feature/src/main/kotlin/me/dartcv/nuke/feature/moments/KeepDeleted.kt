package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.reflect.WireFields
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.arg

/**
 * What others delete stays on this phone. The server does not say what was deleted; it is missing where an answer should have it. Such a
 * post gets a mark in the table of WeChat, which knows nothing of it, so the mark lives as long as the post does.
 */
@Feature(id = "moments.keep_deleted", category = Category.MOMENTS, hotToggle = true)
@Requires(
    queries = [
        MomentsQueries.StoreAnswer::class, MomentsQueries.StorePost::class, MomentsQueries.RemoveComment::class, MomentsQueries.Unlist::class,
        MomentsQueries.UnlistFromTimeline::class, MomentsQueries.UnlistFromAlbum::class, MomentsQueries.UnlistNewer::class,
        MomentsQueries.UnlistNewerFromAlbum::class, MomentsQueries.Delete::class, MomentsQueries.Get::class, MomentsQueries.Update::class,
        MomentsQueries.OwnId::class, MomentsQueries.OfRow::class, MomentsQueries.TimeText::class,
    ],
)
object KeepDeleted : FeatureEntry {
    override fun FeatureScope.install() {
        keepPosts()
        keepComments()
        // After a feature that writes the whole line anew.
        mapResult<String?>(MomentsQueries.TimeText, priority = HookService.DEFAULT_PRIORITY + 1) {
            val post = StoredPost(checkNotNull(Members.invoke(queries.method(MomentsQueries.OfRow), receiver)))
            if (it != null && post.isDeleted) "$it · ${Strings.get(R.string.moments_deleted)}" else it
        }
    }

    private fun FeatureScope.keepPosts() {
        // WeChat takes posts out of a list for other reasons too, such as the user's wish.
        val storing = ThreadLocal<Unit>()
        before(MomentsQueries.StoreAnswer) { storing.set(Unit) }
        after(MomentsQueries.StoreAnswer) { storing.remove() }
        before(MomentsQueries.Unlist) {
            val post = StoredPost(checkNotNull(receiver))
            if (storing.get() == null || isOwn(post.author)) return@before
            post.lists = post.lists or DELETED
            returnEarly(null)
        }
        // Those would be gone before the answer is compared with what is there.
        skip(MomentsQueries.UnlistNewer, MomentsQueries.UnlistNewerFromAlbum)
        // What is older than the answer leaves the lists until the user scrolls down to it. A deleted post would not come back then.
        before(MomentsQueries.UnlistFromTimeline, MomentsQueries.UnlistFromAlbum) {
            val where = args.size - 1
            args[where] = "${args[where]} AND (sourceType & $DELETED) = 0"
        }

        val get = queries.method(MomentsQueries.Get)
        val update = queries.method(MomentsQueries.Update)
        before(MomentsQueries.Delete) {
            val post = Members.invoke(get, receiver, args[0])?.let(::StoredPost) ?: return@before
            if (isOwn(post.author)) return@before
            post.lists = post.lists or DELETED
            Members.invoke(update, receiver, args[0], post.info)
            returnEarly(false)
        }
    }

    private fun FeatureScope.keepComments() {
        skip(MomentsQueries.RemoveComment)
        val states = WireFields(queries.method(MomentsQueries.StorePost).parameterTypes[1])
        var comments: CommentFields? = null
        before(MomentsQueries.StorePost) {
            val post = StoredPost(args[0] ?: return@before)
            // It is there again. WeChat stores the post only if it was not in the list.
            if (post.isDeleted) post.lists = post.lists and (DELETED or arg<Int>(3)).inv()

            val answer = checkNotNull(args[1])
            if (Members.fieldOrNull(answer, "NoChange") != 0) return@before
            val known = commentsOf(states.parse(post.state ?: return@before))
            val current = commentsOf(answer)
            // An answer may have only some of the comments.
            if (known.isEmpty() || Members.fieldOrNull(answer, "CommentCount") as Int > current.size) return@before
            val fields = comments ?: CommentFields(known[0].javaClass).also { comments = it }
            val ids = current.mapTo(HashSet(), fields::id)
            val lost = known.filter { fields.id(it) != 0 && fields.id(it) !in ids && !isOwn(fields.author(it)) }
            if (lost.isEmpty()) return@before
            val mark = "[${Strings.get(R.string.moments_deleted)}] "
            for (comment in lost) if (!fields.text(comment).startsWith(mark)) fields.setText(comment, mark + fields.text(comment))
            // WeChat sorts them right after this.
            current.addAll(lost)
            Members.set(answer, "CommentCount", current.size)
            Members.set(answer, "CommentUserListCount", current.size)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun commentsOf(state: Any): MutableList<Any> = Members.fieldOrNull(state, "CommentUserList") as MutableList<Any>

    /** A bit that WeChat does not use in the column with the lists a post is in. */
    private const val DELETED = 1 shl 24
    private val StoredPost.isDeleted: Boolean get() = lists and DELETED != 0
}

private class CommentFields(type: Class<*>) {
    private val wire = WireFields(type)
    private val author = wire.bytes(1)
    private val text = wire.bytes(5)
    private val id = wire.number(7)

    fun author(comment: Any): String = author.get(comment) as String? ?: ""
    fun text(comment: Any): String = text.get(comment) as String? ?: ""
    fun setText(comment: Any, value: String) = text.set(comment, value)
    fun id(comment: Any): Int = id.getInt(comment)
}

/** Whether [uid] is the user's; needs [MomentsQueries.OwnId]. */
internal fun FeatureScope.isOwn(uid: String): Boolean = uid == Members.invoke(queries.method(MomentsQueries.OwnId), null)
