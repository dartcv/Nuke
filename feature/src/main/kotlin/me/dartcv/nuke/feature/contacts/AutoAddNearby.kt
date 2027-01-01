package me.dartcv.nuke.feature.contacts

import android.view.Menu
import android.view.MenuItem
import java.io.File
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.chat.protobufStrings
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.NearbyQueries
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Keeps the people that the nearby people page loads, and adds an item to the menu of that page which shows them. WeChat
 * 8.0.81 has no action of its own to add them all, so the names are kept here for the user to look up.
 */
@Feature(id = "contacts.auto_add_nearby", category = Category.CONTACTS)
@Requires(queries = [NearbyQueries.OnSceneEnd::class, NearbyQueries.People::class])
@Optional(queries = [NearbyQueries.Page::class, NearbyQueries.CreateMenu::class, NearbyQueries.MenuClick::class])
object AutoAddNearby : FeatureEntry {
    val show = actionOption()

    private class Found(val username: String, val nickname: String)

    override fun FeatureScope.install() {
        val people = queries.field(NearbyQueries.People)
        fun collect(page: Any) {
            val found = decode(people.get(page) as? List<*> ?: return)
            if (found.isNotEmpty()) save(found)
        }
        after(NearbyQueries.OnSceneEnd) { collect(checkNotNull(receiver)) }
        onTap(show) { showFound() }

        // An item that cannot be tapped would be useless, so either all of this is there or none.
        if (!listOf(NearbyQueries.Page, NearbyQueries.CreateMenu, NearbyQueries.MenuClick).all(::isAvailable)) return
        val type = queries.clazz(NearbyQueries.Page)
        val id = R.string.feature_contacts_auto_add_nearby_menu
        // WeChat goes by the place of its items, so this one must come after all of them.
        after(NearbyQueries.CreateMenu) {
            if (outcome is Outcome.Returned) arg<Menu>(0).add(0, id, 0, Strings.get(id))
        }
        before(NearbyQueries.MenuClick) {
            if (arg<MenuItem>(0).itemId != id) return@before
            returnEarly(null)
            ui.activity?.takeIf(type::isInstance)?.let(::collect)
            post { showFound() }
        }
    }

    private fun FeatureScope.showFound() {
        val found = load()
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_auto_add_nearby_title),
                text = if (found.isEmpty()) Strings.get(R.string.feature_contacts_auto_add_nearby_empty)
                else found.joinToString("\n") { "${it.nickname} (${it.username})" },
                buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
            )
        }
    }

    private fun decode(list: List<*>): List<Found> = list.mapNotNull { item ->
        if (item == null) return@mapNotNull null
        val bytes = runCatching { Members.call(item, "toByteArray") as? ByteArray }.getOrNull() ?: return@mapNotNull null
        val fields = protobufStrings(bytes)
        val username = fields[1]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        Found(username, fields[2]?.takeIf { it.isNotBlank() } ?: username)
    }

    private fun FeatureScope.file(): File = File(folder, "nearby.txt")

    private fun FeatureScope.save(found: List<Found>) = synchronized(AutoAddNearby) {
        val all = (load() + found).distinctBy { it.username }
        runCatching { file().writeText(all.joinToString("\n") { "${it.username}\t${it.nickname.replace('\n', ' ')}" }) }
    }

    private fun FeatureScope.load(): List<Found> = synchronized(AutoAddNearby) {
        val file = file()
        if (!file.isFile) return emptyList()
        file.readLines().mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) Found(parts[0], parts[1]) else null
        }.distinctBy { it.username }
    }
}
