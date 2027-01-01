package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.without
import me.dartcv.nuke.feature.home.hideConversations
import me.dartcv.nuke.feature.home.refreshHidden
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ContactListQueries
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg
import java.lang.ref.WeakReference

/**
 * Leaves the chosen friends and groups out of the conversations, the address book, the search, the notifications and the number
 * of unread messages. Nothing about them changes, and a button shows them until the user leaves WeChat.
 */
@Feature(id = "contacts.hide", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.LoadPage::class, ConversationListQueries.Belongs::class, ConversationListQueries.EntryId::class,
        ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class, ConversationListQueries.TotalUnread::class,
        ConversationListQueries.UpdateUnread::class,
        ContactListQueries.Addresses::class, ContactListQueries.RefreshAddresses::class, ContactListQueries.Found::class,
        ContactListQueries.Notify::class,
    ],
)
object Hide : FeatureEntry {
    val peers = peerListOption()
    val show = actionOption()

    /** One Activity leaves before the next one comes. */
    internal const val LEFT_MS = 1_000L

    private class Hidden(@Volatile var ids: Set<String>)

    override fun FeatureScope.install() {
        val hidden = Hidden(config[peers].toSet())
        var addresses = WeakReference<Any>(null)
        fun change(ids: Collection<String>) {
            hidden.ids = ids.toSet()
            refreshHidden()
            refresh(addresses.get())
        }
        config.onChange { change(config[peers]) }
        onTap(show) {
            change(emptySet())
            ui.toast(R.string.notice_contacts_shown)
        }
        ui.onActivity { _, isFront ->
            if (!isFront) post(LEFT_MS) { if (ui.activity == null && hidden.ids.size != config[peers].size) change(config[peers]) }
        }
        onCloseUi { refresh(addresses.get()) }

        hideConversations { it in hidden.ids }
        before(ContactListQueries.Addresses) {
            addresses = WeakReference(receiver)
            val entries = arg<List<Any>>(0)
            val contact = entries.firstOrNull()?.javaClass?.contactField() ?: return@before
            args[0] = entries.without { contactId(contact.get(it)) in hidden.ids } ?: return@before
        }
        before(ContactListQueries.Found) {
            val entries = args[0]?.javaClass?.instanceFields { it == List::class.java }?.single() ?: return@before
            val found = entries.get(args[0]) as List<*>? ?: return@before
            // What was found names the friend, the group or the conversation in one of several texts; the others hold what the user reads.
            val texts = found.firstOrNull()?.javaClass?.instanceFields { it == String::class.java } ?: return@before
            entries.set(args[0], found.without { entry -> texts.any { it.get(entry) in hidden.ids } } ?: return@before)
        }
        // Not even while they are shown: a notification stays when WeChat is left.
        before(ContactListQueries.Notify) { if (args[1] in config[peers]) returnEarly(null) }
    }

    private fun FeatureScope.refresh(addresses: Any?) {
        // The last argument is for the caller's compiler, and WeChat insists on null.
        if (addresses != null) Members.invoke(queries.method(ContactListQueries.RefreshAddresses), null, addresses, null, 1, null)
    }
}
