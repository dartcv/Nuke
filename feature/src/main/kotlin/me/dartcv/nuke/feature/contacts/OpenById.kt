package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.SingleClassQuery
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Opens the page about a person or a group, or the chat with them, by the id that WeChat knows them by. */
@Feature(id = "contacts.open_by_id", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [InfoPageQueries.PersonPage::class, InfoPageQueries.GroupPage::class, InfoPageQueries.ChatPage::class])
object OpenById : FeatureEntry {
    val open = actionOption()

    private const val LONGEST_ID = 128

    override fun FeatureScope.install() = onTap(open) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_open_by_id_title),
                input = TextInput(hint = "wxid_… / …@chatroom", maxLength = LONGEST_ID),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.contact_open_chat)) { start(InfoPageQueries.ChatPage, "Chat_User", typed) },
                    DialogButton(Strings.get(R.string.contact_open_page), isMain = true) {
                        if (Conversations.isGroup(typed.trim())) start(InfoPageQueries.GroupPage, "RoomInfo_Id", typed)
                        else start(InfoPageQueries.PersonPage, "Contact_User", typed)
                    },
                ),
            )
        }
    }

    private fun FeatureScope.start(page: SingleClassQuery, extra: String, typed: String) {
        val activity = ui.activity ?: return
        val id = typed.trim().ifEmpty { return }
        activity.startActivity(
            Intent(activity, queries.clazz(page)).apply {
                putExtra(extra, id)
                // Otherwise a chat leads back to the main screen.
                putExtra("finish_direct", true)
            },
        )
    }
}
