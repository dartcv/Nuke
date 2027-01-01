package me.dartcv.nuke.feature.home

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewGroup.MarginLayoutParams
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerGroup
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.peerGroupsOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.ConversationMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Tabs above the conversations, each of which shows a part of them. Those of the user can also be the only place of their chats, as a folder is. */
@Feature(id = "home.groups", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.LoadPage::class, ConversationListQueries.Belongs::class, ConversationListQueries.EntryId::class,
        ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
        ConversationListQueries.TotalUnread::class, ConversationListQueries.UpdateUnread::class,
        ConversationMenuQueries.Create::class, ConversationMenuQueries.Select::class,
    ],
    capabilities = [ListConversations::class],
)
object GroupTabs : FeatureEntry {
    enum class Kind { UNREAD, GROUPS, FRIENDS, OFFICIAL }

    val kinds = enumSetOption(Kind.UNREAD, Kind.GROUPS, Kind.FRIENDS, Kind.OFFICIAL)
    val own = peerGroupsOption(maxPeers = MAX_PEERS, groups = true)
    val apart = boolOption(default = false)
    val numbers = boolOption(default = true)

    /** With neither [kind] nor [peers] it is the one for all. */
    internal class Tab(val title: String, val kind: Kind? = null, val peers: Set<String>? = null) {
        fun has(id: String, isUnread: () -> Boolean): Boolean = when {
            // What is pinned may be folded up below this entry, whatever it is.
            id == "message_fold" || kind == null && peers == null -> true
            peers != null -> id in peers
            kind == Kind.UNREAD -> isUnread()
            // The box with the groups that the user has put there.
            kind == Kind.GROUPS -> Conversations.isGroup(id) || id == "conversationboxservice"
            kind == Kind.FRIENDS -> Conversations.peerOf(id)?.type == PeerType.FRIEND
            else -> id.startsWith("gh_") || id == "officialaccounts" || id == "service_officialaccounts"
        }

        /** New messages in [all] that came with a notification. */
        fun unreadIn(all: List<Conversation>): Int =
            if (kind == null && peers == null) 0 else all.sumOf { if (!it.isMuted && has(it.peer.id) { it.unread > 0 }) it.unread else 0 }
    }

    override fun FeatureScope.install() {
        val home = Home(this)
        onCloseUi(home::detach)
        filterConversations { !home.selected.has(it.id, it::isUnread) || home.selected.peers == null && it.id in home.apart }
        leaveOutOfUnread { it in home.apart }
        watchConversations { home.refresh() }
        ui.onActivity { _, front -> if (front) home.refresh() }
        config.onChange(home::rebuild)
        val canMove = { id: String -> config[own].isNotEmpty() && Conversations.peerOf(id) != null }
        addToConversationMenu(R.string.home_groups_move, { id -> Strings.get(R.string.home_groups_move).takeIf { canMove(id) } }) { move(it) }
    }

    /** A dialog that puts the conversation into one of the user's tabs, or takes it out. */
    private fun FeatureScope.move(id: String) {
        ui.dialog {
            DialogContent(
                Strings.get(R.string.home_groups_move),
                items = config[own].map { Strings.get(if (id in it.peers) R.string.home_groups_remove else R.string.home_groups_add, it.name) },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = { index ->
                    val moved = moved(config[own], index, id)
                    if (moved == null) ui.toast(R.string.notice_home_groups_full) else config[own] = moved
                },
            )
        }
    }

    /** [groups] with [id] added to the one at [index], or without it there; null when it has no room. A tab does not stay without chats. */
    internal fun moved(groups: List<PeerGroup>, index: Int, id: String): List<PeerGroup>? {
        val peers = groups[index].peers
        if (id !in peers && peers.size >= MAX_PEERS) return null
        val changed = groups[index].copy(peers = if (id in peers) peers - id else peers + id)
        return groups.mapIndexedNotNull { i, group -> if (i != index) group else changed.takeIf { it.peers.isNotEmpty() } }
    }

    internal fun FeatureScope.tabs(): List<Tab> = buildList {
        add(Tab(Strings.get(R.string.home_groups_all)))
        for (kind in config[kinds].sorted()) add(Tab(Strings.get(titleOf(kind)), kind))
        for (group in config[own]) add(Tab(group.name, peers = group.peers.toSet()))
    }

    private fun FeatureScope.apart(): Set<String> = if (config[apart]) config[own].flatMapTo(HashSet()) { it.peers } else emptySet()

    private fun titleOf(kind: Kind): Int = when (kind) {
        Kind.UNREAD -> R.string.option_home_groups_kinds_unread
        Kind.GROUPS -> R.string.option_home_groups_kinds_groups
        Kind.FRIENDS -> R.string.option_home_groups_kinds_friends
        Kind.OFFICIAL -> R.string.option_home_groups_kinds_official
    }

    /** Main thread, except for [selected]. */
    private class Home(private val scope: FeatureScope) {
        private var tabs = scope.tabs()

        /** What has its place only in the tabs of the user. */
        @Volatile
        var apart = scope.apart()
            private set

        @Volatile
        var selected = tabs.first()
            private set
        private var unread = emptyList<Conversation>()
        private var strip: Strip? = null
        private var isCounting = false

        fun refresh() {
            attach()
            if (isCounting || !scope.config[numbers]) return
            isCounting = true
            // Rows come in many at once, and while the user scrolls.
            scope.post(1_000) {
                scope.caps.newCall(ListConversations, ListConversations.Request(limit = 500)).enqueue { result ->
                    scope.post {
                        isCounting = false
                        if (result is CapResult.Ok) unread = result.value.conversations.filter { it.unread > 0 }
                        fill()
                    }
                }
            }
        }

        fun rebuild() {
            tabs = scope.tabs()
            selected = tabs.firstOrNull { it.title == selected.title } ?: tabs.first()
            apart = scope.apart()
            fill()
            scope.refreshHidden()
            refresh()
        }

        fun detach() {
            strip?.remove()
            strip = null
        }

        private fun attach() {
            // Asked for every row that comes into sight.
            if (strip?.isAttachedToWindow == true) return
            val list = scope.conversationList() ?: return
            if (strip?.list === list) return
            strip = Strip.above(list, scope.ui.activity) ?: return
            fill()
        }

        private fun fill() {
            val numbered = scope.config[numbers]
            val common = unread.filter { it.peer.id !in apart }
            strip?.fill(tabs.map { tab -> tab to if (numbered) tab.unreadIn(if (tab.peers == null) common else unread) else 0 }, selected) {
                if (it === selected) return@fill
                selected = it
                fill()
                scope.reloadConversations()
            }
        }
    }

    /** The view with the tabs. The [list] makes room for it by its margin, which WeChat sets to leave its own bar free. */
    private class Strip(val list: View, private var above: Int) : HorizontalScrollView(list.context), View.OnLayoutChangeListener {
        private val row = LinearLayout(context)
        private val size = context.dp(40f).toInt()

        init {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(row, MATCH_PARENT, MATCH_PARENT)
            val parent = list.parent as ViewGroup
            parent.addView(this, parent.indexOfChild(list) + 1, MarginLayoutParams(MATCH_PARENT, size).apply { topMargin = above })
            makeRoom(above + size)
            list.addOnLayoutChangeListener(this)
        }

        fun fill(tabs: List<Pair<Tab, Int>>, selected: Tab, onTap: (Tab) -> Unit) {
            row.removeAllViews()
            for ((tab, unread) in tabs) row.addView(title(context, if (unread > 0) "${tab.title} $unread" else tab.title, tab === selected).apply { setOnClickListener { onTap(tab) } })
        }

        /** WeChat sets the margin anew when the window changes. */
        override fun onLayoutChange(v: View, left: Int, top: Int, right: Int, bottom: Int, oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
            val margin = (list.layoutParams as MarginLayoutParams).topMargin
            if (margin == above + size) return
            above = margin
            post {
                layoutParams = (layoutParams as MarginLayoutParams).apply { topMargin = above }
                makeRoom(above + size)
            }
        }

        fun remove() {
            list.removeOnLayoutChangeListener(this)
            makeRoom(above)
            (parent as? ViewGroup)?.removeView(this)
        }

        private fun makeRoom(margin: Int) {
            list.layoutParams = (list.layoutParams as MarginLayoutParams).apply { topMargin = margin }
        }

        companion object {
            /** Null as long as WeChat has not set the margin. It sets one only where there is none. */
            fun above(list: View, activity: Activity?): Strip? {
                val margin = (list.layoutParams as? MarginLayoutParams)?.topMargin ?: return null
                return if (margin > 0 || activity?.isInMultiWindowMode == true) Strip(list, margin) else null
            }
        }
    }

    private fun title(context: Context, text: String, isSelected: Boolean) = TextView(context).apply {
        this.text = text
        textSize = 15f
        gravity = Gravity.CENTER
        val side = context.dp(14f).toInt()
        setPadding(side, 0, side, 0)
        setTextColor(if (isSelected) SELECTED else OTHER)
        if (isSelected) typeface = Typeface.DEFAULT_BOLD
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT)
    }

    private const val MAX_PEERS = 200

    /** Both can be read on WeChat's light and dark backgrounds. */
    private const val SELECTED = 0xFF07C160.toInt()
    private const val OTHER = 0xFF888888.toInt()
}
