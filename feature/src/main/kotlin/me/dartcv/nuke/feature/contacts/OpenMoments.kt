package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.home.addToConversationMenu
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationMenuQueries
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a conversation with a friend leads to their Moments. */
@Feature(id = "contacts.open_moments", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [ConversationMenuQueries.Create::class, ConversationMenuQueries.Select::class, InfoPageQueries.PersonPosts::class])
object OpenMoments : FeatureEntry {
    override fun FeatureScope.install() = addToConversationMenu(
        R.string.menu_open_moments,
        title = { id -> if (Conversations.peerOf(id)?.type == PeerType.FRIEND) Strings.get(R.string.menu_open_moments) else null },
    ) { id ->
        val activity = ui.activity ?: return@addToConversationMenu
        activity.startActivity(Intent(activity, queries.clazz(InfoPageQueries.PersonPosts)).apply { putExtra("sns_userName", id) })
    }
}
