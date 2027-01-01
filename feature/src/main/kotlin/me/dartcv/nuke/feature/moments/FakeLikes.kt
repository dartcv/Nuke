package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.allFriends
import me.dartcv.nuke.feature.common.ownerOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.reflect.WireFields
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Adds likes of friends to a post on this screen alone. They are added while WeChat draws a post and never reach its tables, so neither
 * the server nor other features take them for real ones.
 */
@Feature(id = "moments.fake_likes", category = Category.MOMENTS, hotToggle = true)
@Requires(
    queries = [
        MomentsQueries.OfRow::class, MomentsQueries.PostOfTouch::class, MomentsQueries.Menu::class, MomentsQueries.PicturesMenu::class,
        MomentsQueries.MenuTaps::class, MomentsQueries.PicturesMenuTap::class, MomentsQueries.LikesOfRow::class, MomentsQueries.StateOfRow::class,
        MomentsQueries.IsSameRow::class, MomentsQueries.LikesOfPage::class, MomentsQueries.OfPage::class, MomentsQueries.Get::class,
        MomentsQueries.Update::class, MomentsActionQueries.Storage::class,
    ],
    capabilities = [ListFriends::class],
)
object FakeLikes : FeatureEntry {
    private const val MOST = 500

    /** Posts that keep their likes; the one that was there first goes. */
    private const val KEPT = 200

    override fun FeatureScope.install() {
        val book = JsonBook(File(folder, "likes.json")) { JSONObject() }
        // The wxids by the post.
        val likes = ConcurrentHashMap<Long, List<String>>()
        background {
            val saved = book.read()
            for (id in saved.keys()) likes.putIfAbsent(id.toLong(), saved.getJSONArray(id).let { list -> List(list.length(), list::getString) })
        }
        val changed = ConcurrentHashMap.newKeySet<Long>()
        showInTimeline(likes, changed)
        showOnPage(likes)

        fun give(post: StoredPost, people: List<String>) = background {
            book.change {
                it.remove("${post.id}")
                if (people.isNotEmpty()) it.put("${post.id}", JSONArray(people))
                if (it.length() > KEPT) it.remove(it.keys().next())
            }
            if (people.isEmpty()) likes -= post.id else likes[post.id] = people
            changed += post.id
            // Nothing in it is new, but the timeline compares its rows after that.
            val storage = Members.invoke(queries.method(MomentsActionQueries.Storage), null)
            val stored = Members.invoke(queries.method(MomentsQueries.Get), storage, post.id) ?: return@background
            Members.invoke(queries.method(MomentsQueries.Update), storage, post.id, stored)
        }
        addToPostMenu(R.string.menu_fake_likes, "like", fits = { it.id != 0L && !it.isAd }) { post ->
            ask(likes[post.id].orEmpty()) { give(post, it) }
        }
    }

    private fun FeatureScope.showInTimeline(likes: Map<Long, List<String>>, changed: MutableSet<Long>) {
        val ofRow = queries.method(MomentsQueries.OfRow)
        val stateOf = queries.method(MomentsQueries.StateOfRow)
        // Others read the same object to change it and store it.
        val drawing = ThreadLocal<Unit>()
        before(MomentsQueries.LikesOfRow) { drawing.set(Unit) }
        after(MomentsQueries.LikesOfRow) { drawing.remove() }
        mapResult<Any>(MomentsQueries.StateOfRow) { state ->
            if (drawing.get() == null) return@mapResult state
            val post = StoredPost(checkNotNull(Members.invoke(ofRow, receiver)))
            val people = likes[post.id] ?: return@mapResult state
            val bytes = Members.call(state, "toByteArray") as ByteArray
            WireFields(stateOf.returnType).parse(bytes + entries(people - likers(state)))
        }
        mapResult<Boolean>(MomentsQueries.IsSameRow) { isSame ->
            val post = Members.invoke(ofRow, ownerOf(checkNotNull(receiver), ofRow.declaringClass))?.let(::StoredPost)
            isSame && (post == null || !changed.remove(post.id))
        }
    }

    private fun FeatureScope.showOnPage(likes: Map<Long, List<String>>) {
        val ofPage = queries.method(MomentsQueries.OfPage)
        val type = WireFields(queries.method(MomentsQueries.StateOfRow).returnType)
        before(MomentsQueries.LikesOfPage) {
            val post = Members.invoke(ofPage, receiver, false)?.let(::StoredPost) ?: return@before
            val people = likes[post.id] ?: return@before
            val real = args[0] as List<*>
            args[0] = real + likesIn(type.parse(entries(people - names(real))))
        }
    }

    private fun likesIn(state: Any) = Members.fieldOrNull(state, "LikeUserList") as List<*>

    private fun likers(state: Any) = names(likesIn(state))

    private fun names(entries: List<*>): Set<String> {
        val author = WireFields((entries.firstOrNull() ?: return emptySet()).javaClass).bytes(AUTHOR)
        return entries.mapTo(HashSet()) { author.get(it) as String? ?: "" }
    }

    /** The likes of [people] as a part of an SnsObject. What stands behind such a message adds to its lists. */
    private fun entries(people: List<String>): ByteArray = ByteArrayOutputStream().apply {
        for (id in people) {
            val name = id.toByteArray()
            // No wxid comes near the 127 bytes from which on a length takes two.
            val entry = byteArrayOf(key(AUTHOR, 2), name.size.toByte()) + name + byteArrayOf(key(KIND, 0), LIKE)
            write(byteArrayOf(key(LIKES, 2), entry.size.toByte()) + entry)
        }
    }.toByteArray()

    private fun key(field: Int, wireType: Int): Byte = (field shl 3 or wireType).toByte()

    private const val LIKES = 9
    private const val AUTHOR = 1
    private const val KIND = 4
    private const val LIKE: Byte = 1

    private fun FeatureScope.ask(chosen: List<String>, onPeople: (List<String>) -> Unit) {
        val title = Strings.get(R.string.menu_fake_likes)
        val ways = listOf(R.string.fake_likes_choose, R.string.fake_likes_random, R.string.fake_likes_remove).take(if (chosen.isEmpty()) 2 else 3)
        ui.dialog {
            DialogContent(
                title = title, text = Strings.get(R.string.fake_likes_note), items = ways.map { Strings.get(it) },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = {
                    when (ways[it]) {
                        R.string.fake_likes_choose -> choose(title, chosen, onPeople)
                        R.string.fake_likes_random -> askNumber(title, onPeople)
                        else -> onPeople(emptyList())
                    }
                },
            )
        }
    }

    private fun FeatureScope.choose(title: String, chosen: List<String>, onPeople: (List<String>) -> Unit) {
        ui.dialog {
            DialogContent(
                title = title, peers = PeerChoice(groups = false, limit = MOST, chosen = chosen),
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel)), DialogButton(Strings.get(R.string.web_confirm), isMain = true) { onPeople(peers) }),
            )
        }
    }

    private fun FeatureScope.askNumber(title: String, onPeople: (List<String>) -> Unit) {
        ui.dialog {
            DialogContent(
                title = title, input = TextInput(hint = Strings.get(R.string.fake_likes_number), maxLength = 3),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val number = typed.trim().toIntOrNull()?.takeIf { it in 1..MOST } ?: return@DialogButton ui.toast(R.string.fake_likes_number)
                        allFriends { result ->
                            if (result is CapResult.Ok) onPeople(result.value.shuffled().take(number).map { it.peer.id })
                            else ui.toast(R.string.contact_inviter_failed)
                        }
                    },
                ),
            )
        }
    }
}
