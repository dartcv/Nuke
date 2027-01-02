package me.dartcv.nuke.feature.home

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.FrameLayout
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.MainScreenQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * The title bar over the conversations looks like QQ's: the user with a status, a plus sign, and below it a sheet with round
 * corners that begins with a field to search. The status is for show; nobody else sees it.
 */
@Feature(id = "home.qq_title_bar", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
        ConversationListQueries.AddRecyclerHeader::class, ConversationListQueries.RemoveRecyclerHeader::class,
        ConversationListQueries.OpenChat::class, MainScreenQueries.Pager::class, MainScreenQueries.TabBar::class, AvatarQueries.Show::class,
    ],
    capabilities = [GetAccount::class],
)
@Optional(
    queries = [
        PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Channels::class,
        PageQueries.MiniPrograms::class, PageQueries.Favorites::class, PageQueries.Cards::class, PageQueries.Stickers::class, PageQueries.Search::class,
        PageQueries.AddFriend::class, PageQueries.QrCode::class, PageQueries.Labels::class, PageQueries.Settings::class,
    ],
    capabilities = [MarkRead::class],
)
object QqTitleBar : FeatureEntry {
    /** As in QQ, with its signs. */
    enum class Status(internal val title: Int, private val color: Long, private vararg val lines: Float) {
        ONLINE(R.string.option_home_qq_title_bar_status_online, 0xFF1ED487),
        AWAY(R.string.option_home_qq_title_bar_status_away, 0xFFFFB02E, .5f, .25f, .5f, .55f, .5f, .55f, .7f, .55f),
        BUSY(R.string.option_home_qq_title_bar_status_busy, 0xFFFF5A5A, .28f, .5f, .72f, .5f),
        INVISIBLE(R.string.option_home_qq_title_bar_status_invisible, 0xFFFF9D4D, .28f, .38f, .72f, .38f, .28f, .62f, .72f, .62f),
        NONE(R.string.option_home_qq_title_bar_status_none, 0);

        internal fun mark(): Drawable? = if (this == NONE) null else StatusMark(color.toInt(), *lines)
    }

    val status = enumOption(Status.ONLINE)
    val text = stringOption(maxLength = 20)
    val search = boolOption(default = true)
    val blue = boolOption(default = true)
    val entries = enumSetOption(
        Shortcut.SCAN, Shortcut.PAY, Shortcut.MOMENTS, Shortcut.CHANNELS, Shortcut.MINI_PROGRAMS, Shortcut.FAVORITES, Shortcut.SEARCH, Shortcut.SETTINGS,
    )

    override fun FeatureScope.install() {
        val home = Home(this)
        // As for RailLayout: only with the rows is all there.
        watchConversations { home.refresh() }
        ui.onActivity { activity, front -> if (front && activity === mainScreen()) home.askForUser() }
        config.onChange(home::rebuild)
        onCloseUi(home::remove)
    }

    /** What stands below the name. */
    internal fun FeatureScope.about(): String = config[text].trim().ifEmpty { Strings.get(config[status].title) }

    /** A dialog with all of them. */
    internal fun FeatureScope.chooseStatus() {
        ui.dialog {
            DialogContent(
                Strings.get(R.string.option_home_qq_title_bar_status_title),
                items = Status.entries.map { Strings.get(it.title) },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = { config[status] = Status.entries[it] },
            )
        }
    }

    /**
     * The colour of the status bar, which is [now], where [from] becomes [to]. WeChat lets its colour fade while the user pulls down
     * the list, and has others on other pages, which stay.
     */
    internal fun statusColor(now: Int, from: Int, to: Int): Int = if (now and RGB == from and RGB) now and RGB.inv() or (to and RGB) else now

    /** Main thread. */
    private class Home(private val scope: FeatureScope) {
        private var layout: Layout? = null
        private var user: GetAccount.Response? = null
        private var sheet = header()

        fun refresh() {
            sheet.attach()
            if (layout?.isThere != true) scope.post { place() }
        }

        fun rebuild() {
            remove()
            sheet = header()
            refresh()
        }

        fun remove() {
            sheet.detach()
            layout?.remove()
            layout = null
        }

        /** The name may have changed on a page that is closed now. */
        fun askForUser() {
            scope.caps.newCall(GetAccount, Unit).enqueue { result ->
                if (result !is CapResult.Ok) return@enqueue
                scope.post {
                    if (user == result.value) return@post
                    user = result.value
                    layout?.let(::fill)
                }
            }
        }

        private fun header() = ListHeader(scope, rank = 0, { scope.conversationList() }) { list ->
            SearchSheet(list.context, colors(list.context), if (scope.config[search]) ({ layout?.search() }) else null)
        }

        private fun place() {
            if (layout?.isThere == true) return
            layout?.remove()
            layout = null
            val parts = scope.mainParts(scope.conversationList() ?: return) ?: return
            val window = scope.mainScreen()?.window ?: return
            val signs = signsOf(parts.bar)
            // WeChat fills its bar later than the list.
            if (signs.size < 2) return
            layout = Layout(parts, window, colors(parts.bar.context), signs) { colors, isReal -> TitleBar(parts.bar.context, colors, if (isReal) taps() else null) }
                .also(::fill)
            if (user == null) askForUser()
        }

        private fun colors(context: Context) = TitleColors.of(context, scope.config[blue])

        private fun taps() = with(QqTitleBar) {
            TitleTaps(
                onAvatar = { scope.sidePanel(scope.config[entries]) },
                onName = { scope.chooseStatus() },
                onPlus = { layout?.plus() },
                onSearch = if (scope.config[search]) null else ({ layout?.search() }),
            )
        }

        private fun fill(layout: Layout) {
            val user = user ?: return
            for (bar in layout.bars) {
                bar.show(user.nickname.orEmpty(), scope.config[status].mark(), with(QqTitleBar) { scope.about() })
                Members.invoke(scope.queries.method(AvatarQueries.Show), null, bar.avatar, user.uid, 0.5f, false)
            }
        }
    }

    /** The signs at the right of WeChat's bar: the last one opens the menu, and the one before the search. */
    internal fun signsOf(bar: View): List<View> = bar.tree().filter { it is ViewGroup && it.isClickable && it.isClickedAlone() }.toList()

    /** The bar itself takes taps too, and has all others in it. */
    private fun View.isClickedAlone() = hasOnClickListeners() && tree().drop(1).none { it is ViewGroup && it.isClickable }

    /**
     * Lies over WeChat's bar and goes with it, and has a copy for the one that WeChat shows in its place while the user pulls down
     * the list. Main thread.
     */
    private class Layout(
        private val parts: MainParts,
        private val window: Window,
        private val colors: TitleColors,
        private val signs: List<View>,
        make: (TitleColors, isReal: Boolean) -> TitleBar,
    ) : ViewTreeObserver.OnPreDrawListener {
        private val bar = make(colors, true)
        private val copy = make(colors, false)
        private val corners = SheetCorners(parts.page.context, colors.bar)
        private val toolbar = parts.bar.getChildAt(0)
        private val observer = parts.bar.viewTreeObserver
        private val before = barColor(parts.bar.context)
        private var hasLooked = false
        val bars = listOf(bar, copy)
        val isThere: Boolean get() = bar.isAttachedToWindow && corners.isAttachedToWindow

        init {
            parts.bar.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, toolbar.height))
            parts.page.addView(corners, FrameLayout.LayoutParams(MATCH_PARENT, corners.context.dp(CORNER).toInt()))
            observer.addOnPreDrawListener(this)
        }

        fun plus() {
            signs.last().performClick()
        }

        fun search() {
            signs[signs.size - 2].performClick()
        }

        override fun onPreDraw(): Boolean {
            val isInFront = parts.isInFront
            val isShown = isInFront && parts.bar.visibility == View.VISIBLE
            bar.show(isInFront)
            corners.show(isShown)
            corners.translationY = parts.bar.bottom + parts.bar.translationY
            if (bar.layoutParams.height != toolbar.height) bar.layoutParams = bar.layoutParams.apply { height = toolbar.height }
            if (isInFront) paint(before, colors.bar) else paint(colors.bar, before)
            if (isShown) hasLooked = false else if (isInFront) addCopy()
            // Never holds back a frame, as in RailLayout.
            return true
        }

        private fun View.show(isShown: Boolean) {
            val visibility = if (isShown) View.VISIBLE else View.GONE
            if (this.visibility != visibility) this.visibility = visibility
        }

        /** WeChat sets it again on many occasions, but not when its own colour is the same as before. */
        @Suppress("DEPRECATION") // WeChat's pages do not reach below the status bar.
        private fun paint(from: Int, to: Int) {
            val now = window.statusBarColor
            val color = statusColor(now, from, to)
            if (color != now) window.statusBarColor = color
        }

        /** The other bar is in the first header of the list, which is off the screen while the user scrolls. */
        private fun addCopy() {
            if (hasLooked || copy.parent != null) return
            hasLooked = true
            val own = parts.body.findViewById<View>(nameOfSign(parts.body.context))?.parent as? View ?: return
            val around = own.parent as? FrameLayout ?: return
            // That of WeChat's, which is behind it.
            val radius = copy.context.dp(8f)
            val color = colors.bar
            copy.background = GradientDrawable().apply {
                setColor(color)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            // It begins a little above the other one.
            copy.setPadding(0, own.top, 0, 0)
            around.addView(copy, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }

        /** WeChat keeps the name of this one, unlike those of most views. */
        @Suppress("DiscouragedApi")
        private fun nameOfSign(context: Context) = context.resources.getIdentifier("actionbar_up_indicator", "id", context.packageName)

        fun remove() {
            if (observer.isAlive) observer.removeOnPreDrawListener(this)
            for (view in listOf(bar, copy, corners)) (view.parent as? ViewGroup)?.removeView(view)
            paint(colors.bar, before)
        }
    }

    private const val RGB = 0xFFFFFF
}
