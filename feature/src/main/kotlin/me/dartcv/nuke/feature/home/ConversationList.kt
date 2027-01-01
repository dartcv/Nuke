package me.dartcv.nuke.feature.home

import android.app.Activity
import android.content.ContentValues
import android.view.View
import android.widget.HeaderViewListAdapter
import android.widget.ListView
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.hook.Outcome
import java.lang.reflect.Method
import java.lang.reflect.Modifier

// The conversations on the main screen. A feature that uses these names all of ConversationListQueries in @Requires.

/** A row and what it shows from now on. */
internal class ConversationRow(val view: View, val conversation: ListedConversation) {
    val id get() = conversation.id
}

/** What an entry of the list stands for, as of now. [id] is also that of a box, such as the one with the public accounts. */
internal class ListedConversation(val id: String, private val conversation: () -> Any?) {
    /** Whether there are new messages, or the user has marked it as unread. */
    val isUnread: Boolean get() = (values?.getAsInteger("unReadCount") ?: 0) > 0 || (values?.getAsInteger("attrflag") ?: 0) and MARKED_UNREAD != 0
    val isPinned: Boolean get() = (values?.getAsLong("flag") ?: 0) and PINNED != 0L

    private val values by lazy(LazyThreadSafetyMode.NONE) { conversation()?.let { Members.call(it, "convertTo") } as ContentValues? }

    private companion object {
        const val PINNED = 1L shl 62
        const val MARKED_UNREAD = 1 shl 20
    }
}

/** Main thread. [bound] hears of each conversation that a row shows from now on; WeChat uses rows again for others. */
internal fun FeatureScope.watchConversations(bound: (ConversationRow) -> Unit) {
    val conversationOf = listedConversations()
    val views = queries.method(ConversationListQueries.BindRow).parameterTypes[1].instanceFields { View::class.java.isAssignableFrom(it) }
    onCloseUi { reloadConversations() }
    after(ConversationListQueries.BindRow) {
        if (outcome !is Outcome.Returned) return@after
        val holder = args[1] ?: return@after
        val part = views.firstNotNullOf { it.get(holder) as View? }
        // The row has the holder as its tag.
        val row = generateSequence(part) { it.parent as? View }.first { it.tag === holder }
        bound(ConversationRow(row, conversationOf(args[2]!!)))
    }
    post { reloadConversations() }
}

/**
 * Leaves each conversation for which [hides] says so out of the list and out of the number of unread messages on the tab. It is
 * asked on several threads, for every conversation that WeChat loads and for every one that changes; it must be quick.
 * [refreshHidden] makes WeChat ask again.
 */
internal fun FeatureScope.hideConversations(hides: (id: String) -> Boolean) {
    filterConversations { hides(it.id) }
    leaveOutOfUnread(hides)
}

/** Leaves the conversations for which [hides] says so out of the number of unread messages alone. */
internal fun FeatureScope.leaveOutOfUnread(hides: (id: String) -> Boolean) {
    onCloseUi { updateUnread() }
    after(ConversationListQueries.TotalUnread) {
        val total = (outcome as? Outcome.Returned)?.value as Int? ?: return@after
        outcome = Outcome.Returned(total - unreadById(receiver ?: return@after).entries.sumOf { (id, count) -> if (hides(id)) count else 0 })
    }
    post { updateUnread() }
}

/** Main thread. What [hideConversations] hides has changed. */
internal fun FeatureScope.refreshHidden() {
    reloadConversations()
    updateUnread()
}

private fun FeatureScope.updateUnread() {
    val tabs = mainScreen()?.let { Members.call(it, "getHomeUI") }?.let { Members.call(it, "getMainTabUI") } ?: return
    Members.invoke(queries.method(ConversationListQueries.UpdateUnread), tabs)
}

/** WeChat adds up the numbers in a helper of [counter], which has them by id, and by id too when each conversation last changed. */
private fun unreadById(counter: Any): Map<String, Int> {
    val helper = counter.javaClass.instanceFields { type -> type.instanceFields { it == Map::class.java }.size == 2 }.single().get(counter) ?: return emptyMap()
    return synchronized(helper) {
        helper.javaClass.instanceFields { it == Map::class.java }.map { it.get(helper) as Map<*, *> }
            .firstOrNull { it.values.firstOrNull() is Int }.orEmpty().entries.associate { (id, count) -> id as String to count as Int }
    }
}

/**
 * Leaves out of the list alone what [hides] says, asked as in [hideConversations]. [reloadConversations] makes the list ask again.
 */
internal fun FeatureScope.filterConversations(hides: (ListedConversation) -> Boolean) {
    val load = queries.method(ConversationListQueries.LoadPage)
    val page = PageFields(load)
    val conversationOf = listedConversations()
    fun isHidden(entry: Any?) = entry != null && hides(conversationOf(entry))

    onCloseUi { reloadConversations() }
    after(ConversationListQueries.LoadPage) {
        val loaded = (outcome as? Outcome.Returned)?.value ?: return@after
        @Suppress("UNCHECKED_CAST")
        val entries = page.entries.get(loaded) as MutableList<Any?>? ?: return@after
        if (!entries.removeAll(::isHidden)) return@after
        // The list goes on from the last entry it got. Without one it would ask for the same page for ever.
        if (entries.isNotEmpty() || !page.hasMore.getBoolean(loaded)) return@after
        val request = args[0]
        page.start.setLong(request, page.next.getLong(loaded))
        outcome = Outcome.Returned(Members.invoke(load, receiver, request))
    }
    mapResult<Boolean>(ConversationListQueries.Belongs) { it && !isHidden(args[0]) }
    post { reloadConversations() }
}

/** Finds out what an entry of the list stands for. */
internal fun FeatureScope.listedConversations(): (entry: Any) -> ListedConversation {
    val idOf = queries.method(ConversationListQueries.EntryId)
    val conversation = idOf.declaringClass.instanceFields { it == queries.method(ConversationListQueries.BindRow).parameterTypes[3] }.single()
    return { entry -> ListedConversation(Members.invoke(idOf, entry) as String) { conversation.get(entry) } }
}

/** Main thread. Has the list load everything anew. */
internal fun FeatureScope.reloadConversations() {
    val list = conversationList() ?: return
    val adapter = adapterOf(list) ?: return
    val reload = queries.methods(ConversationListQueries.Reload).first { it.declaringClass.isInstance(adapter) }
    Members.invoke(reload, adapter)
}

/** Main thread. The view with the rows; null while there is no main screen. */
internal fun FeatureScope.conversationList(): View? {
    return conversationListIn((mainScreen() ?: return null).window.decorView)
}

/** Main thread; null while there is none. Needs [ConversationListQueries.MainScreen]. */
internal fun FeatureScope.mainScreen() = Members.invoke(queries.method(ConversationListQueries.MainScreen), null) as Activity?

internal fun FeatureScope.conversationListIn(screen: View): View? {
    val kinds = listOf(ConversationListQueries.ClassicView, ConversationListQueries.RecyclerView).map(queries::clazz)
    return screen.tree().firstOrNull { view -> kinds.any { it.isInstance(view) } }
}

/** What fills [list], without what Android puts around it for a header. */
internal fun adapterOf(list: View): Any? = when (val adapter = if (list is ListView) list.adapter else Members.call(list, "getAdapter")) {
    is HeaderViewListAdapter -> adapter.wrappedAdapter
    else -> adapter
}

/** Both kinds of the list ask with an object that has the place to start at, and get one with the entries and the next place. */
private class PageFields(load: Method) {
    private val response = load.returnType
    val entries = response.instanceFields { List::class.java.isAssignableFrom(it) }.single()
    val hasMore = response.instanceFields { it == Boolean::class.javaPrimitiveType }.single()
    val next = response.instanceFields { it == Long::class.javaPrimitiveType }.single()

    /** The other one, which is final, is when it was asked. */
    val start = load.parameterTypes[0].instanceFields { it == Long::class.javaPrimitiveType }.single { !Modifier.isFinal(it.modifiers) }
}
