package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Opens a local copy of a group chat under the second id that WeChat accepts for it: the same id with two at signs before
 * `chatroom`. Messages in it stay on this phone; red packets sent in it are not real ones that others can open.
 */
@Feature(id = "contacts.split_group", category = Category.CONTACTS)
@Requires(queries = [InfoPageQueries.ChatPage::class])
object SplitGroup : FeatureEntry {
    val open = actionOption()

    override fun FeatureScope.install() = onTap(open) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_split_group_title),
                text = Strings.get(R.string.feature_contacts_split_group_text),
                peers = PeerChoice(groups = true, limit = 1),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_contacts_split_group_open), isMain = true) {
                        val peer = peers.firstOrNull() ?: return@DialogButton ui.toast(R.string.notice_pick_peer)
                        if (!Conversations.isGroup(peer)) return@DialogButton ui.toast(R.string.feature_contacts_split_group_only_group)
                        val activity = ui.activity ?: return@DialogButton
                        val split = peer.substringBefore("@") + "@@chatroom"
                        activity.startActivity(
                            Intent(activity, queries.clazz(InfoPageQueries.ChatPage)).apply {
                                putExtra("Chat_User", split)
                                putExtra("Chat_Mode", 1)
                                putExtra("finish_direct", true)
                            },
                        )
                    },
                ),
            )
        }
    }
}
