package me.dartcv.nuke.feature.home

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RelativeLayout
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.AddedViews
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.filledIcon
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File

/** A button over the conversations that opens what the user has chosen. It stays where the user drags it. */
@Feature(id = "home.quick_button", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
        ConversationListQueries.OpenChat::class,
    ],
)
@Optional(queries = [PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Favorites::class])
object QuickButton : FeatureEntry {
    enum class Entry { SCAN, PAY, SERVICES, MOMENTS, FAVORITES, CHAT, SETTINGS }

    val entries = enumSetOption(Entry.SCAN, Entry.PAY, Entry.SETTINGS)

    override fun FeatureScope.install() {
        val added = AddedViews(this)
        val place = Place(File(folder, "place"))
        var button: View? = null
        // The list is there as soon as it shows a conversation. In its page the button goes with it, and below a chat that opens.
        watchConversations {
            if (button?.isAttachedToWindow == true) return@watchConversations
            val page = conversationList()?.parent as? ViewGroup ?: return@watchConversations
            if (button?.parent !== page) button = button(page, place).also { added.add(it, page) }
        }
    }

    private fun FeatureScope.tapped() {
        val shortcuts = chosen(config[entries]).filter { has(it) }
        if (shortcuts.size == 1) return open(shortcuts.single())
        ui.dialog {
            DialogContent(
                Strings.get(R.string.feature_home_quick_button_title),
                items = shortcuts.map { Strings.get(it.title) },
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                onItem = { open(shortcuts[it]) },
            )
        }
    }

    internal fun chosen(entries: Set<Entry>): List<Shortcut> = Shortcut.entries.filter { shortcut -> entries.any { it.name == shortcut.name } }

    private fun FeatureScope.button(page: ViewGroup, place: Place): View = ImageView(page.context).apply {
        contentDescription = Strings.get(R.string.feature_home_quick_button_title)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(GREEN)
        }
        elevation = context.dp(6f)
        setImageResource(context.filledIcon("add"))
        setColorFilter(Color.WHITE)
        val inside = context.dp(14f).toInt()
        setPadding(inside, inside, inside, inside)
        val size = context.dp(52f).toInt()
        layoutParams = RelativeLayout.LayoutParams(size, size)
        foregroundGravity = Gravity.CENTER
        setOnClickListener { tapped() }
        Drag(this, page) { x, y -> background { place.write(x, y) } }
        background { place.read().let { (x, y) -> post { Drag.move(this, page, x, y) } } }
    }

    /** Lets the user move a view within its page. [dropped] gets the place as a part of the room there is in each direction. */
    private class Drag(private val view: View, private val page: ViewGroup, private val dropped: (Float, Float) -> Unit) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
        private var startX = 0f
        private var startY = 0f
        private var isMoving = false

        init {
            view.setOnTouchListener(this)
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX - view.translationX
                    startY = event.rawY - view.translationY
                    isMoving = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = event.rawX - startX
                    val y = event.rawY - startY
                    if (!isMoving && maxOf(Math.abs(x - view.translationX), Math.abs(y - view.translationY)) > slop) {
                        isMoving = true
                        view.isPressed = false
                        // The pages of the tabs move sideways too.
                        view.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (isMoving) {
                        view.translationX = x.coerceIn(0f, room(page.width, view.width))
                        view.translationY = y.coerceIn(0f, room(page.height, view.height))
                    }
                }
                MotionEvent.ACTION_UP -> if (isMoving) dropped(view.translationX / room(page.width, view.width), view.translationY / room(page.height, view.height))
            }
            return isMoving
        }

        companion object {
            fun move(view: View, page: ViewGroup, x: Float, y: Float) {
                if (page.width == 0) return view.post { move(view, page, x, y) }.let { }
                view.translationX = x * room(page.width, view.layoutParams.width)
                view.translationY = y * room(page.height, view.layoutParams.height)
            }

            private fun room(all: Int, own: Int): Float = (all - own).coerceAtLeast(1).toFloat()
        }
    }

    /** Where the button is, kept in [file]. */
    internal class Place(private val file: File) {
        fun read(): Pair<Float, Float> {
            val parts = (if (file.isFile) file.readText() else "").split(' ').mapNotNull { it.toFloatOrNull()?.takeIf { part -> part in 0f..1f } }
            return if (parts.size == 2) parts[0] to parts[1] else START
        }

        fun write(x: Float, y: Float) = file.writeText("$x $y")
    }

    /** Above the tabs at the right. */
    private val START = 0.94f to 0.82f
    private const val GREEN = 0xFF07C160.toInt()
}
