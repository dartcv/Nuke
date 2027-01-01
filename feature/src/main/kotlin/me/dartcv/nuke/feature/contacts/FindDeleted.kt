package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.CheckFriend
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.friendsNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject
import java.io.File

/**
 * Asks for one friend after the other whether they still have the user, when the user starts it. It goes on where it stopped the
 * last time, and begins again once all friends were asked about. Nothing happens to those it finds.
 */
@Feature(id = "contacts.find_deleted", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [InfoPageQueries.PersonPage::class], capabilities = [CheckFriend::class, ListFriends::class, GetAccount::class])
object FindDeleted : FeatureEntry {
    val most = intOption(default = 100, range = 10..500)
    val start = actionOption()
    val results = actionOption()

    internal val PAUSE_MS = 4_000L..9_000L

    /** After so many unconfirmed friends and no other, the answers say something about the user's account and not about the friends. */
    internal const val DOUBTFUL = 8

    /** What the server says in place of an answer when it was asked too often: in both kinds of Chinese, and in English. */
    private val TOO_OFTEN = listOf("\u9891\u7e41", "\u983b\u7e41", "too often", "too frequent")

    override fun FeatureScope.install() {
        val book = Checked(JsonBook(File(folder, "checked.json")) { JSONObject() })
        onTap(start) {
            withState(book) { state ->
                val open = state.friends.filter { it.peer.id !in state.checked }
                // All were asked about: a new round.
                val isNew = open.isEmpty()
                val next = (if (isNew) state.friends else open).shuffled().take(config[most])
                if (next.isEmpty()) return@withState
                val minutes = (next.size * (PAUSE_MS.first + PAUSE_MS.last) / 2 / 60_000).toInt() + 1
                confirm(Strings.get(R.string.feature_contacts_find_deleted_title), Strings.get(R.string.contact_find_ask, next.size, minutes)) {
                    run(book, state.account, next, isNew)
                }
            }
        }
        onTap(results) { withState(book) { show(it, null) } }
    }

    private fun FeatureScope.run(book: Checked, account: String, next: List<Friend>, isNew: Boolean) {
        var isToClear = isNew
        // Those of this run as long as nobody was confirmed.
        val doubtful = ArrayList<String>()
        var anyConfirmed = false
        fun check(friend: Friend): String? {
            if (accountNow() != account) return Strings.get(R.string.contact_other_account)
            if (isToClear) book.clear(account)
            isToClear = false
            val id = friend.peer.id
            val answer = when (val result = caps.newCall(CheckFriend, CheckFriend.Request(friend.peer)).execute()) {
                is CapResult.Ok -> result.value
                // Deleted by the user since it began.
                is CapResult.Err -> return if (result.error.code == ErrorCode.NOT_FOUND) null else result.error.message
            }
            answer.reason?.let { reason -> if (TOO_OFTEN.any { it in reason }) return reason }
            book.add(account, id, answer.isConfirmed)
            if (answer.isConfirmed) anyConfirmed = true else if (!anyConfirmed) doubtful += id
            if (anyConfirmed || doubtful.size < DOUBTFUL) return null
            book.forget(account, doubtful)
            return answer.reason ?: Strings.get(R.string.contact_find_doubtful)
        }
        oneByOne(Strings.get(R.string.feature_contacts_find_deleted_title), next, PAUSE_MS, ::check) { _, problem ->
            withState(book) { show(it, problem) }
        }
    }

    private fun FeatureScope.show(state: State, problem: String?) {
        val found = state.friends.filter { state.checked[it.peer.id] == false }
        val asked = state.friends.count { it.peer.id in state.checked }
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.option_contacts_find_deleted_results_title),
                text = listOfNotNull(problem, Strings.get(R.string.contact_find_result, asked, state.friends.size, found.size)).joinToString("\n\n"),
                items = found.map { it.name },
                buttons = listOf(DialogButton(Strings.get(R.string.web_close))),
                onItem = { place ->
                    val activity = ui.activity ?: return@DialogContent
                    activity.startActivity(Intent(activity, queries.clazz(InfoPageQueries.PersonPage)).apply { putExtra("Contact_User", found[place].peer.id) })
                },
            )
        }
    }

    private class State(val account: String, val friends: List<Friend>, val checked: Map<String, Boolean>)

    /** [action] runs on the main thread. People of WeCom are left out, as they cannot get transfers. */
    private fun FeatureScope.withState(book: Checked, action: (State) -> Unit) = background {
        val account = accountNow()
        val friends = (friendsNow() as? CapResult.Ok)?.value
        val state = if (account == null || friends == null) null else State(account, friends.filterNot { it.peer.id.endsWith("@openim") }, book.of(account))
        post { if (state == null) ui.toast(R.string.contact_not_ready) else action(state) }
    }

    /** Who was asked about, by account, and whether they were confirmed. */
    private class Checked(private val book: JsonBook) {
        fun of(account: String): Map<String, Boolean> = book.read().optJSONObject(account)?.let { all -> all.keys().asSequence().associateWith(all::getBoolean) }.orEmpty()
        fun clear(account: String) = book.change { it.remove(account) }
        fun add(account: String, id: String, isConfirmed: Boolean) =
            book.change { all -> all.put(account, (all.optJSONObject(account) ?: JSONObject()).put(id, isConfirmed)) }
        fun forget(account: String, ids: List<String>) = book.change { all -> all.optJSONObject(account)?.let { ids.forEach(it::remove) } }
    }
}
