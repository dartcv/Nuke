package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.moments.DeletePost
import me.dartcv.nuke.capability.spec.moments.ListPosts
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.contacts.oneByOne
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.time.Instant
import java.time.ZoneId

/** Deletes several posts of the user's own after one question. Only those that this phone has can be chosen. */
@Feature(id = "moments.batch", category = Category.MOMENTS, hotToggle = true)
@Requires(capabilities = [GetAccount::class, ListPosts::class, DeletePost::class])
object OwnPosts : FeatureEntry {
    val delete = actionOption()

    private const val PAGE = 100
    private const val MOST = 300
    private const val SHOWN = 40
    private val PAUSE_MS = 4_000L..9_000L

    override fun FeatureScope.install() {
        onTap(delete) {
            background {
                val account = accountNow()
                val posts = account?.let(Conversations::peerOf)?.let { ownPosts(it) }
                post {
                    when {
                        posts == null -> ui.toast(R.string.contact_inviter_failed)
                        posts.isEmpty() -> ui.toast(R.string.moments_batch_none)
                        else -> choose(account, posts)
                    }
                }
            }
        }
    }

    /** The newest first; null when they cannot be read. */
    private fun FeatureScope.ownPosts(author: Peer): List<ListPosts.Post>? {
        val posts = ArrayList<ListPosts.Post>()
        do {
            val page = caps.newCall(ListPosts, ListPosts.Request(author, offset = posts.size, limit = PAGE)).execute() as? CapResult.Ok ?: return null
            posts += page.value.posts
        } while (page.value.posts.size == PAGE && posts.size < MOST)
        return posts
    }

    private fun FeatureScope.choose(account: String, posts: List<ListPosts.Post>) {
        val title = Strings.get(R.string.option_moments_batch_delete_title)
        ui.dialog {
            DialogContent(
                title = title, text = Strings.get(R.string.moments_batch_note), items = posts.map(::line), limit = posts.size,
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) { chosen ->
                        if (chosen.isNotEmpty()) confirm(title, Strings.get(R.string.moments_batch_ask, chosen.size)) { delete(title, account, chosen.map(posts::get)) }
                    },
                ),
            )
        }
    }

    private fun line(post: ListPosts.Post): String {
        val day = Instant.ofEpochSecond(post.time).atZone(ZoneId.systemDefault()).toLocalDate()
        val text = (post.content as? Element.Text)?.text?.replace('\n', ' ')?.take(SHOWN) ?: Strings.get(R.string.moments_batch_no_text)
        return "$day  $text"
    }

    private fun FeatureScope.delete(title: String, account: String, posts: List<ListPosts.Post>) = background {
        val records = RecordBook(folder)
        val record = records.add(title, Outcome.UNKNOWN)
        post {
            oneByOne(title, posts, PAUSE_MS, step = { post ->
                if (accountNow() != account) Strings.get(R.string.contact_other_account)
                else (caps.newCall(DeletePost, DeletePost.Request(post.postId)).execute() as? CapResult.Err)?.error?.message
            }) { done, problem ->
                val result = listOfNotNull(Strings.get(R.string.contact_progress, done, posts.size), problem)
                background { records.finish(record, if (problem == null) Outcome.DONE else Outcome.FAILED, result.joinToString("; ")) }
                ui.dialog {
                    DialogContent(title = title, text = result.joinToString("\n\n"), buttons = listOf(DialogButton(Strings.get(R.string.web_close))))
                }
            }
        }
    }
}
