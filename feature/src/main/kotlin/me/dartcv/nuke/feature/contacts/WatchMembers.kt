package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.MINUTE_MS
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.repeatedly
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject
import java.io.File

/**
 * Tells in a group, with a line that only the user sees, who has gone or has another name there. WeChat says nothing of that, but its
 * server sends the list of the members when it changes, so the list is compared with the last one.
 */
@Feature(id = "contacts.watch_members", category = Category.CONTACTS, hotToggle = true)
@Requires(capabilities = [GetAccount::class, ListGroupMembers::class, AddNote::class])
object WatchMembers : FeatureEntry {
    enum class Change { LEFT, RENAMED, JOINED }

    val groups = peerListOption(maxItems = 50)
    val changes = enumSetOption(Change.LEFT, Change.RENAMED)

    private const val ROUND_MS = 2 * MINUTE_MS

    /** More in one line would hide the chat. */
    private const val SHOWN = 10

    override fun FeatureScope.install() {
        val folder = File(folder, "members").apply { mkdirs() }
        repeatedly(ROUND_MS / 4) {
            val account = accountNow()
            for (id in config[groups].filter(Conversations::isGroup)) {
                if (isClosed || account == null) break
                // Kept for each account, since who is missing from one may be there for the other.
                look(Conversations.peerOf(id)!!, account, JsonBook(File(folder, "$account $id.json"), ::JSONObject))
            }
            ROUND_MS
        }
        // What happens while this is off is no news later.
        onClose { folder.deleteRecursively() }
    }

    private fun FeatureScope.look(peer: Peer, account: String, book: JsonBook) {
        val result = caps.newCall(ListGroupMembers, ListGroupMembers.Request(peer.id)).execute() as? CapResult.Ok ?: return
        val members = result.value.members
        // The list of a group that the user has left is no longer kept up.
        if (members.none { it.id == account }) return
        val known = book.read()
        val names = members.associate { it.id to Pair(it.nickname.orEmpty(), it.name.orEmpty()) }
        val lines = if (known.length() == 0) emptyList() else linesOf(known, names, config[changes])
        if (known.length() == names.size && names.all { (id, name) -> known.has(id) && known.nameOf(id) == name }) return
        // First on disk, so that nothing is told twice.
        book.change { all ->
            all.keys().asSequence().toList().forEach(all::remove)
            names.forEach { (id, name) -> all.put(id, JSONObject().put(NICKNAME, name.first).put(NAME, name.second)) }
        }
        if (lines.isNotEmpty()) caps.newCall(AddNote, AddNote.Request(peer, lines.joinToString("\n").take(500))).execute()
    }

    /** [known] and [names] have for each member the name in the group and the one everywhere, which may be empty. */
    internal fun linesOf(known: JSONObject, names: Map<String, Pair<String, String>>, wanted: Set<Change>): List<String> {
        fun Pair<String, String>.shown() = first.ifEmpty { second }
        fun List<String>.told(change: Change, text: (String) -> String): List<String> =
            if (change !in wanted) emptyList() else take(SHOWN).map(text) + if (size > SHOWN) listOf(Strings.get(R.string.feature_contacts_watch_members_more, size - SHOWN)) else emptyList()
        val ids = known.keys().asSequence().toList()
        val gone = ids.filter { it !in names }.told(Change.LEFT) { Strings.get(R.string.feature_contacts_watch_members_left, known.nameOf(it).shown().ifEmpty { it }, it) }
        val renamed = ids.filter { it in names && known.nameOf(it).first != names.getValue(it).first }.told(Change.RENAMED) {
            val name = names.getValue(it)
            Strings.get(R.string.feature_contacts_watch_members_renamed, known.nameOf(it).shown().ifEmpty { it }, name.shown().ifEmpty { it })
        }
        val joined = names.keys.filter { !known.has(it) }.told(Change.JOINED) { Strings.get(R.string.feature_contacts_watch_members_joined, names.getValue(it).shown().ifEmpty { it }) }
        return gone + renamed + joined
    }

    private fun JSONObject.nameOf(id: String) = getJSONObject(id).let { it.optString(NICKNAME) to it.optString(NAME) }

    private const val NICKNAME = "n"
    private const val NAME = "a"
}
