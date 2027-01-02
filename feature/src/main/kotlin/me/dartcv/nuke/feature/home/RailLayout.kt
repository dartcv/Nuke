package me.dartcv.nuke.feature.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.hostColor
import me.dartcv.nuke.feature.common.hostIcon
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.MainScreenQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import kotlin.math.abs

/**
 * A rail with the time and the shortcuts beside the conversations, which get the place of the title bar. It belongs to the page
 * of the conversations, so the other tabs stay as they are.
 */
@Feature(id = "home.rail_layout", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
        ConversationListQueries.OpenChat::class, MainScreenQueries.Pager::class, MainScreenQueries.TabBar::class,
    ],
)
@Optional(
    queries = [
        PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Channels::class,
        PageQueries.MiniPrograms::class, PageQueries.Favorites::class, PageQueries.Cards::class, PageQueries.Stickers::class, PageQueries.Search::class,
        PageQueries.AddFriend::class, PageQueries.QrCode::class, PageQueries.Labels::class, PageQueries.Settings::class,
    ],
    capabilities = [MarkRead::class],
)
object RailLayout : FeatureEntry {
    /** The search is in the title bar otherwise. */
    val entries = enumSetOption(Shortcut.SEARCH, Shortcut.SCAN, Shortcut.PAY, Shortcut.MOMENTS, Shortcut.FAVORITES, Shortcut.SETTINGS)
    val hideTop = boolOption(default = true)

    override fun FeatureScope.install() {
        var layout: Layout? = null
        fun remove() {
            layout?.remove()
            layout = null
        }
        fun place() {
            if (layout?.isThere == true) return
            remove()
            layout = partsOf(conversationList() ?: return)?.let { Layout(it, rail(it), config[hideTop]) }
        }
        // WeChat sets the content of its main screen after the Activity has come to the front, and only then are there rows. They
        // are bound in the middle of a layout.
        watchConversations { if (layout?.isThere != true) post { place() } }
        config.onChange {
            remove()
            place()
        }
        onCloseUi(::remove)
    }

    /** What is moved on the main screen. [page] is that of the conversations in [pager], and [body] all in it that holds the list. */
    internal class Parts(val pager: View, val page: ViewGroup, val body: View, val bar: View, val tabs: View?)

    /** Null while the list is not on the screen. */
    private fun FeatureScope.partsOf(list: View): Parts? {
        val above = generateSequence(list) { it.parent as? View }.toList()
        val pager = above.indexOfFirst(queries.clazz(MainScreenQueries.Pager)::isInstance)
        if (pager < 2) return null
        val content = above.firstOrNull { it.id == android.R.id.content } ?: return null
        val around = content.parent as? ViewGroup ?: return null
        // A chat that opens has a bar of its own elsewhere.
        val bar = (0 until around.childCount).map(around::getChildAt).firstOrNull { it.javaClass.name == BAR } ?: return null
        val tabs = content.tree().firstOrNull(queries.clazz(MainScreenQueries.TabBar)::isInstance)
        return Parts(above[pager], above[pager - 1] as ViewGroup, above[pager - 2], bar, tabs)
    }

    /** Whether [page] is the one that [pager] shows, or that takes more than half of it. */
    internal fun isInFront(scrollX: Int, left: Int, width: Int): Boolean = abs(scrollX - left) * 2 < width

    /**
     * What the visibility of the bar becomes, which is [now]. Only what was [hidden] here comes back: WeChat hides the bar itself
     * on the tab of the user, and with GONE. INVISIBLE keeps its room, by which WeChat lays out its pages.
     */
    internal fun barVisibility(now: Int, hides: Boolean, hidden: Boolean): Int = when {
        hides && now == View.VISIBLE -> View.INVISIBLE
        !hides && hidden && now == View.INVISIBLE -> View.VISIBLE
        else -> now
    }

    /** Puts [rail] in its place, and keeps everything there: WeChat shows its bar again on many occasions. Main thread. */
    private class Layout(private val parts: Parts, private val rail: View, private val hidesBar: Boolean) : ViewTreeObserver.OnPreDrawListener {
        private val body = parts.body.layoutParams as MarginLayoutParams
        private val left = body.leftMargin
        private val top = body.topMargin
        private val observer = parts.bar.viewTreeObserver
        private var isBarHidden = false

        /** The rows scroll away under the status bar. */
        private val cover = View(rail.context).apply { setBackgroundColor(barColor(context)) }
        val isThere: Boolean get() = rail.isAttachedToWindow && parts.bar.isAttachedToWindow

        init {
            parts.page.addView(cover, FrameLayout.LayoutParams(MATCH_PARENT, 0))
            parts.page.addView(rail, FrameLayout.LayoutParams(rail.context.dp(WIDTH).toInt(), MATCH_PARENT))
            observer.addOnPreDrawListener(this)
        }

        override fun onPreDraw(): Boolean {
            showBar(hides = hidesBar && isInFront(parts.pager.scrollX, parts.page.left, parts.pager.width))
            pad(if (hidesBar) parts.bar.top else parts.bar.bottom, parts.tabs?.height ?: 0)
            place(left + rail.layoutParams.width, if (hidesBar) top - parts.bar.height else top)
            // Never holds back a frame: should WeChat move the page too, there would be none any more.
            return true
        }

        private fun showBar(hides: Boolean) {
            val visibility = barVisibility(parts.bar.visibility, hides, isBarHidden)
            isBarHidden = hides
            if (parts.bar.visibility != visibility) parts.bar.visibility = visibility
        }

        private fun place(left: Int, top: Int) {
            val now = parts.body.layoutParams as MarginLayoutParams
            if (now.leftMargin == left && now.topMargin == top) return
            now.leftMargin = left
            now.topMargin = top
            parts.body.layoutParams = now
        }

        private fun pad(top: Int, bottom: Int) {
            if (rail.paddingTop != top || rail.paddingBottom != bottom) rail.setPadding(0, top, 0, bottom)
            if (!hidesBar || cover.layoutParams.height == top) return
            cover.layoutParams = cover.layoutParams.apply { height = top }
        }

        fun remove() {
            if (observer.isAlive) observer.removeOnPreDrawListener(this)
            for (view in listOf(rail, cover)) (view.parent as? ViewGroup)?.removeView(view)
            place(left, top)
            showBar(hides = false)
        }
    }

    private fun FeatureScope.rail(parts: Parts): View {
        val context = parts.page.context
        val shown = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            for (shortcut in shortcuts(config[entries])) addView(entry(context, shortcut).apply { setOnClickListener { open(shortcut) } })
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(barColor(context))
            // The rows below do not get its touches.
            isClickable = true
            addView(clock(context), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(shown, MATCH_PARENT, WRAP_CONTENT)
            }
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    /** Hours over minutes; Android keeps it right. */
    private fun clock(context: Context) = TextClock(context).apply {
        format12Hour = "hh\nmm"
        format24Hour = "HH\nmm"
        textSize = 24f
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
        setLineSpacing(0f, 0.9f)
        gravity = Gravity.CENTER
        setTextColor(textColor(context))
        val space = context.dp(12f).toInt()
        setPadding(0, space, 0, space)
    }

    private fun entry(context: Context, shortcut: Shortcut) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = RippleDrawable(ColorStateList.valueOf(0x22808080), null, null)
        val space = context.dp(10f).toInt()
        setPadding(0, space, 0, space)
        val size = context.dp(24f).toInt()
        val icon = ImageView(context).apply {
            setImageResource(context.hostIcon(shortcut.icon))
            setColorFilter(textColor(context))
        }
        addView(icon, size, size)
        val name = TextView(context).apply {
            text = Strings.get(shortcut.title)
            textSize = 10f
            maxLines = 1
            gravity = Gravity.CENTER
            setTextColor(context.hostColor("FG_1", if (context.isNight) 0x80FFFFFF.toInt() else 0x8C000000.toInt()))
            setPadding(0, context.dp(4f).toInt(), 0, 0)
        }
        addView(name, MATCH_PARENT, WRAP_CONTENT)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun barColor(context: Context) = context.hostColor("BW_93", if (context.isNight) 0xFF111111.toInt() else 0xFFEDEDED.toInt())

    private fun textColor(context: Context) = context.hostColor("FG_0", if (context.isNight) 0xCCFFFFFF.toInt() else 0xE5000000.toInt())

    private const val WIDTH = 60f
    private const val BAR = "androidx.appcompat.widget.ActionBarContainer"
}
