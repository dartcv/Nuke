package me.dartcv.nuke.feature.home

import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.HideConversation
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** An entry in the plus menu does the same to many conversations. */
@Feature(id = "home.batch", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [PlusMenuQueries.Tap::class, PlusMenuQueries.Show::class, PlusMenuQueries.Hide::class, PlusMenuQueries.OwnEntry::class, PlusMenuQueries.NewItem::class],
    capabilities = [ListConversations::class, MarkRead::class, MuteConversation::class, HideConversation::class, DeleteHistory::class],
)
object Batch : FeatureEntry {
    /** What can be done, and to which conversations it makes a difference. */
    internal enum class Action(val label: Int, val fits: (Conversation) -> Boolean = { true }) {
        READ(R.string.option_home_swipe_menu_buttons_read, { it.unread > 0 }),
        MUTE(R.string.option_home_swipe_menu_buttons_mute, { !it.isMuted }),
        UNMUTE(R.string.home_unmute, { it.isMuted }),
        HIDE(R.string.option_home_swipe_menu_buttons_hide),
        DELETE(R.string.option_home_swipe_menu_buttons_delete),
    }

    override fun FeatureScope.install() {
        addToPlusMenu(R.string.home_batch, "filled_multiple_choice", onTap = starter())
    }

    /** Shows what can be done, unless it is still at work. Main thread. */
    internal fun FeatureScope.starter(): () -> Unit {
        var isBusy = false
        return {
            if (isBusy) ui.toast(R.string.notice_home_batch_busy) else chooseAction { action, chosen ->
                isBusy = true
                doNext(action, chosen, 0) { failed ->
                    isBusy = false
                    if (failed == 0) ui.toast(R.string.notice_home_batch_done, chosen.size) else ui.toast(R.string.notice_home_batch_failed, chosen.size - failed, failed)
                }
            }
        }
    }

    private fun FeatureScope.chooseAction(then: (Action, List<Peer>) -> Unit) {
        ui.dialog {
            DialogContent(
                Strings.get(R.string.home_batch),
                items = Action.entries.map { Strings.get(it.label) },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = { chooseConversations(Action.entries[it], then) },
            )
        }
    }

    private fun FeatureScope.chooseConversations(action: Action, then: (Action, List<Peer>) -> Unit) {
        caps.newCall(ListConversations, ListConversations.Request(limit = 500)).enqueue { result ->
            if (result !is CapResult.Ok) return@enqueue ui.toast(R.string.notice_conversation_failed)
            val fitting = result.value.conversations.filter(action.fits)
            if (fitting.isEmpty()) return@enqueue ui.toast(R.string.notice_home_batch_none)
            post {
                ui.dialog {
                    DialogContent(
                        Strings.get(action.label),
                        items = fitting.map { it.name },
                        limit = fitting.size,
                        buttons = listOf(
                            DialogButton(Strings.get(R.string.web_cancel)),
                            DialogButton(Strings.get(R.string.web_confirm), isMain = true) { chosen ->
                                val peers = chosen.map { fitting[it].peer }
                                if (action != Action.DELETE) return@DialogButton then(action, peers)
                                val text = Strings.get(R.string.home_batch_delete_text, peers.size)
                                confirm(Strings.get(R.string.home_delete_history_question), text) { then(action, peers) }
                            },
                        ),
                    )
                }
            }
        }
    }

    /** One after the other: WeChat tells its server of each, and its list changes each time. */
    private fun FeatureScope.doNext(action: Action, rest: List<Peer>, failed: Int, done: (failed: Int) -> Unit) {
        val peer = rest.firstOrNull() ?: return done(failed)
        call(action, peer).enqueue { result ->
            post(PACE) { doNext(action, rest.drop(1), if (result is CapResult.Ok) failed else failed + 1, done) }
        }
    }

    private fun FeatureScope.call(action: Action, peer: Peer): Call<*> = when (action) {
        Action.READ -> caps.newCall(MarkRead, MarkRead.Request(peer))
        Action.MUTE -> caps.newCall(MuteConversation, MuteConversation.Request(peer, true))
        Action.UNMUTE -> caps.newCall(MuteConversation, MuteConversation.Request(peer, false))
        Action.HIDE -> caps.newCall(HideConversation, HideConversation.Request(peer))
        Action.DELETE -> caps.newCall(DeleteHistory, DeleteHistory.Request(peer))
    }

    private const val PACE = 300L
}
