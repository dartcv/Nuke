package me.dartcv.nuke.feature.home

import android.view.MotionEvent
import android.view.View
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.feature.api.PanelContent
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.chat.Swipe
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.arg

/** A swipe to the right on the conversations, where WeChat has no page, opens a panel with the time, the shortcuts and the unread chats; the page draws it. */
@Feature(id = "home.side_panel", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.OpenChat::class,
        ConversationListQueries.ClassicTouch::class, ConversationListQueries.RecyclerTouch::class,
    ],
)
@Optional(
    queries = [
        PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Channels::class,
        PageQueries.MiniPrograms::class, PageQueries.Favorites::class, PageQueries.Cards::class, PageQueries.Stickers::class, PageQueries.Search::class,
        PageQueries.AddFriend::class, PageQueries.QrCode::class, PageQueries.Labels::class, PageQueries.Settings::class,
        PlusMenuQueries.Tap::class, PlusMenuQueries.Show::class, PlusMenuQueries.Hide::class, PlusMenuQueries.OwnEntry::class, PlusMenuQueries.NewItem::class,
    ],
    capabilities = [MarkRead::class],
)
object SidePanel : FeatureEntry {
    val entries = enumSetOption(
        Shortcut.SCAN, Shortcut.PAY, Shortcut.MOMENTS, Shortcut.CHANNELS, Shortcut.MINI_PROGRAMS, Shortcut.FAVORITES, Shortcut.SEARCH, Shortcut.SETTINGS,
    )

    /** An entry in the menu behind the plus sign, for whom the swipe is not enough. */
    val plusMenu = boolOption(default = false)

    override fun FeatureScope.install() {
        val pull = Pull(this)
        before(ConversationListQueries.ClassicTouch) { pull.on(this) }
        before(ConversationListQueries.RecyclerTouch) { pull.on(this) }
        // The others are found through these.
        if (listOf(PlusMenuQueries.NewItem, PlusMenuQueries.Show, PlusMenuQueries.Hide).all { isAvailable(it) }) {
            val title = R.string.feature_home_side_panel_title
            addToPlusMenu(title, "filled_menu", { if (config[plusMenu]) Strings.get(title) else null }, pull::open)
        }
        onCloseUi { pull.panel?.close() }
    }

    /** Follows the finger on the list. Main thread. */
    private class Pull(private val scope: FeatureScope) {
        private var swipe: Swipe? = null
        private var isTaken = false
        var panel: OpenDialog? = null
            private set

        fun open() {
            panel = scope.sidePanel(scope.config[entries])
        }

        fun on(frame: BeforeFrame) {
            val event = frame.arg<MotionEvent>(0)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isTaken = false
                    val list = frame.receiver as View
                    swipe = Swipe(list.context.dp(16f), list.context.dp(72f), event.rawX, event.rawY)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isTaken) return frame.returnEarly(true)
                    val path = swipe ?: return
                    path.move(event.rawX, event.rawY)
                    if (path.distance <= 0 || !path.isEnough) return
                    swipe = null
                    isTaken = true
                    // The row under the finger no longer gets its tap or long press.
                    frame.args[0] = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    open()
                }
                else -> {
                    swipe = null
                    if (isTaken) frame.returnEarly(true)
                }
            }
        }
    }
}

/**
 * Opens the panel with the time, the unread chats and those of [chosen] that this WeChat has; null while there is no page to show
 * it over. Needs what [Shortcut] says, and OpenChat.
 */
internal fun FeatureScope.sidePanel(chosen: Set<Shortcut>): OpenDialog? {
    val shown = shortcuts(chosen)
    return ui.dialog {
        DialogContent(
            title = Strings.get(R.string.feature_home_side_panel_title),
            items = shown.map { Strings.get(it.title) },
            panel = PanelContent(shown.map { it.name.lowercase() }, ::openChat),
            buttons = emptyList(),
            onItem = { open(shown[it]) },
        )
    }
}
