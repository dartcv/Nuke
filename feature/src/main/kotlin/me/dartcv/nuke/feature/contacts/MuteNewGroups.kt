package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.groupsNow
import me.dartcv.nuke.feature.common.isTooEarly
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject
import java.io.File
import java.util.Collections

/**
 * Mutes a group once, when the user has just come into it. The feature knows the groups that were there when it was turned on. Another
 * one is new when it begins with a line of WeChat's own, which tells who invited whom; on a new phone old groups come back with a message.
 */
@Feature(id = "contacts.mute_new_groups", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [MessageQueries.Insert::class],
    capabilities = [GetAccount::class, ListGroups::class, ListGroupMembers::class, MuteConversation::class],
)
object MuteNewGroups : FeatureEntry {
    /** Until WeChat has the group's members. */
    private const val PAUSE_MS = 5_000L
    private const val TRIES = 5

    override fun FeatureScope.install() = Groups(this).start()

    private class Groups(private val scope: FeatureScope) {
        private val folder = File(scope.folder, "known")
        private val records = RecordBook(scope.folder)

        /** What need not be looked up again: this is asked with each message. */
        private val seen = Collections.synchronizedSet(HashSet<String>())

        fun start() {
            folder.mkdirs()
            scope.background { scope.accountNow()?.let(::knownOf) }
            scope.after(MessageQueries.Insert) {
                val message = StoredMessage(args[0] ?: return@after)
                if (message.isInGroup) arrived(message.talker, message.isNote)
            }
            // The groups that the user joins while this is off stay as they are.
            scope.onClose { folder.deleteRecursively() }
        }

        private fun arrived(group: String, isNote: Boolean) {
            if (!seen.add(group)) return
            scope.background {
                val account = scope.accountNow()
                val known = account?.let(::knownOf)
                if (known == null) return@background Unit.also { seen -= group }
                if (known.read().has(group)) return@background
                known.change { it.put(group, 1) }
                if (isNote) mute(group, account, 1)
            }
        }

        /** Null while the groups cannot be read. A damaged list begins anew. */
        @Synchronized
        private fun knownOf(account: String): JsonBook? {
            val book = JsonBook(File(folder, "$account.json"), ::JSONObject)
            if (book.read().length() > 0) return book
            val groups = (scope.groupsNow() as? CapResult.Ok)?.value ?: return null
            book.change { known ->
                known.put("", 1)
                groups.forEach { known.put(it.peer.id, 1) }
            }
            return book
        }

        private fun mute(group: String, account: String, tries: Int): Unit = scope.post(PAUSE_MS * tries) {
            scope.background {
                if (scope.isClosed || scope.accountNow() != account) return@background
                val members = (scope.caps.newCall(ListGroupMembers, ListGroupMembers.Request(group)).execute() as? CapResult.Ok)?.value
                // The user's own groups have nobody else to keep quiet.
                if (members?.owner == account) return@background
                val peer = Peer(PeerType.GROUP, group)
                val error = when (val result = scope.caps.newCall(MuteConversation, MuteConversation.Request(peer, true)).execute()) {
                    is CapResult.Ok -> null
                    is CapResult.Err -> result.error
                }
                if (error != null && tries < TRIES && (error.isTooEarly || members == null)) return@background mute(group, account, tries + 1)
                val name = (scope.groupsNow() as? CapResult.Ok)?.value?.firstOrNull { it.peer == peer }?.name ?: group
                records.add(name, if (error == null) Outcome.DONE else if (error.isUncertain) Outcome.UNKNOWN else Outcome.FAILED, error?.message.orEmpty())
            }
        }.let {}
    }
}
