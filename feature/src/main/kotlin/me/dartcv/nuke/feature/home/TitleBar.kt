package me.dartcv.nuke.feature.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.hostColor
import me.dartcv.nuke.feature.common.hostIcon
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings

// What QqTitleBar puts on the main screen, drawn after QQ's.

/** The colours of it all: [bar] behind the title, [sheet] below it where the rows are, and [field] to search on that. */
internal class TitleColors(val bar: Int, val sheet: Int, val field: Int) {
    companion object {
        /** [isBlue] is QQ's light blue; otherwise all follows WeChat, and the features that change its colours. */
        fun of(context: Context, isBlue: Boolean): TitleColors {
            val night = context.isNight
            val sheet = context.hostColor("BW_100", if (night) 0xFF191919.toInt() else 0xFFFFFFFF.toInt())
            return when {
                !isBlue -> TitleColors(barColor(context), sheet, barColor(context))
                night -> TitleColors(0xFF10131A.toInt(), sheet, 0xFF24272E.toInt())
                else -> TitleColors(0xFFEFF3FD.toInt(), sheet, 0xFFF4F8FE.toInt())
            }
        }
    }
}

/** What can be tapped. [onSearch] is null where there is a [SearchSheet] for it. */
internal class TitleTaps(val onAvatar: () -> Unit, val onName: () -> Unit, val onPlus: () -> Unit, val onSearch: (() -> Unit)?)

/**
 * The picture, the name and the status of the user, and a plus sign. Without [taps] it is a picture of the other one, and the
 * touches go to what is below.
 */
internal class TitleBar(context: Context, colors: TitleColors, taps: TitleTaps?) : LinearLayout(context) {
    val avatar = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
        }
    }
    private val name = text(17f, textColor(context))
    private val status = text(10.5f, textColor(context))

    init {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(colors.bar)
        val ring = FrameLayout(context).apply {
            background = ShapeDrawable(OvalShape()).apply { paint.color = if (context.isNight) 0x33FFFFFF else 0xFFFFFFFF.toInt() }
            val width = context.dp(1.5f).toInt()
            setPadding(width, width, width, width)
            addView(avatar, MATCH_PARENT, MATCH_PARENT)
            taps?.let { onTap(Strings.get(R.string.feature_home_side_panel_title), it.onAvatar) }
        }
        val size = context.dp(36f).toInt()
        addView(ring, LayoutParams(size, size).apply { leftMargin = context.dp(SIDE).toInt() })
        val texts = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8.5f).toInt(), 0, context.dp(SIDE).toInt(), 0)
            addView(name, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(status, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(1.5f).toInt() })
            taps?.let { onTap(label = null, it.onName) }
        }
        addView(texts, LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        // What is between the name and the signs is WeChat's, which goes to the top of the list for a double tap.
        addView(View(context), LayoutParams(0, 0, 1f))
        val side = context.dp(48f).toInt()
        // WeChat's own sign to search is below this one, and would get its touches.
        val search = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            if (taps == null) return@apply
            isClickable = true
            val onSearch = taps.onSearch ?: return@apply
            setImageDrawable(sized(context.hostIcon("outlined_search"), 24f))
            onTap(Strings.get(R.string.option_home_quick_button_entries_search), onSearch)
        }
        addView(search, LayoutParams(side, MATCH_PARENT))
        val plus = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageDrawable(Plus(context, textColor(context)))
            taps?.let { onTap(Strings.get(R.string.home_title_plus), it.onPlus) }
        }
        addView(plus, LayoutParams(side + context.dp(8f).toInt(), MATCH_PARENT))
    }

    /** A long name ends before the signs, also where WeChat shows a chat beside the list. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = maxOf(0, MeasureSpec.getSize(widthMeasureSpec) - context.dp(BESIDE_NAME).toInt())
        for (text in listOf(name, status)) if (text.maxWidth != room) text.maxWidth = room
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** [mark] is null where the user wants no status. */
    fun show(title: String, mark: Drawable?, about: String) {
        name.text = title
        status.text = about
        status.visibility = if (mark == null) View.GONE else View.VISIBLE
        val size = context.dp(8.5f).toInt()
        mark?.setBounds(0, 0, size, size)
        status.compoundDrawablePadding = context.dp(4f).toInt()
        status.setCompoundDrawables(mark, null, null, null)
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(color)
    }

    private fun sized(icon: Int, dp: Float): Drawable? {
        if (icon == 0) return null
        val size = context.dp(dp).toInt()
        val drawable = context.getDrawable(icon)?.mutate() ?: return null
        drawable.setTint(textColor(context))
        return LayerDrawable(arrayOf(drawable)).apply { setLayerSize(0, size, size) }
    }

    private fun View.onTap(label: String?, action: () -> Unit) {
        contentDescription = label
        foreground = RippleDrawable(ColorStateList.valueOf(0x22808080), null, null)
        setOnClickListener { action() }
    }
}

/** The top of the white sheet with the rows, as a header of theirs: round corners on the colour of the bar, and the field to search. */
internal class SearchSheet(context: Context, colors: TitleColors, onSearch: (() -> Unit)?) : FrameLayout(context) {
    /** That of the sheet, for what lies on it. */
    val color = colors.sheet

    init {
        val radius = context.dp(CORNER)
        val sheet = GradientDrawable().apply {
            setColor(colors.sheet)
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        }
        background = LayerDrawable(arrayOf(ColorDrawable(colors.bar), sheet))
        // WeChat's adapter takes the taps of a header that has no listener.
        setOnClickListener {}
        if (onSearch != null) {
            val side = context.dp(SIDE).toInt()
            val at = LayoutParams(MATCH_PARENT, context.dp(36f).toInt())
            at.setMargins(side, context.dp(12f).toInt(), side, context.dp(8f).toInt())
            addView(field(colors).apply { setOnClickListener { onSearch() } }, at)
        }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, if (onSearch == null) radius.toInt() else WRAP_CONTENT)
    }

    private fun field(colors: TitleColors) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        val faint = faintColor(context)
        val shape = GradientDrawable().apply {
            setColor(colors.field)
            cornerRadius = context.dp(12f)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x22808080), shape, null)
        val icon = ImageView(context).apply {
            setImageResource(context.hostIcon("outlined_search"))
            imageTintList = ColorStateList.valueOf(faint)
        }
        val size = context.dp(18f).toInt()
        addView(icon, size, size)
        val name = TextView(context).apply {
            text = Strings.get(R.string.option_home_quick_button_entries_search)
            textSize = 16f
            includeFontPadding = false
            setTextColor(faint)
            setPadding(context.dp(6f).toInt(), 0, 0, 0)
        }
        addView(name, WRAP_CONTENT, WRAP_CONTENT)
    }
}

/** The same corners where they stay while the rows go by: what is outside of them, in the colour of the bar. */
internal class SheetCorners(context: Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val outside = Path()

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        val radius = height.toFloat()
        outside.rewind()
        outside.addRect(0f, 0f, width.toFloat(), radius, Path.Direction.CW)
        val inside = Path().apply { addRoundRect(0f, 0f, width.toFloat(), radius * 3, radius, radius, Path.Direction.CW) }
        outside.op(inside, Path.Op.DIFFERENCE)
    }

    override fun onDraw(canvas: Canvas) = canvas.drawPath(outside, paint)
}

/** A round sign for a status in [color], with white [lines] on it from 0 to 1, each of four numbers. */
internal class StatusMark(private val color: Int, private vararg val lines: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    override fun draw(canvas: Canvas) {
        val size = bounds.width().toFloat()
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        paint.color = color
        canvas.drawCircle(size / 2, size / 2, size / 2, paint)
        paint.color = 0xFFFFFFFF.toInt()
        paint.strokeWidth = size * 0.11f
        for (at in lines.indices step 4) canvas.drawLine(lines[at] * size, lines[at + 1] * size, lines[at + 2] * size, lines[at + 3] * size, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Android no longer asks")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Larger and thinner than WeChat's, without a circle. */
private class Plus(context: Context, color: Int) : Drawable() {
    private val size = context.dp(19f).toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = context.dp(1.7f)
        strokeCap = Paint.Cap.ROUND
    }

    override fun draw(canvas: Canvas) {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val reach = (size - paint.strokeWidth) / 2
        // One path, or the middle of a colour that lets light through would be darker.
        canvas.drawPath(cross(x, y, reach), paint.apply { style = Paint.Style.STROKE })
    }

    private fun cross(x: Float, y: Float, reach: Float) = Path().apply {
        moveTo(x - reach, y)
        lineTo(x + reach, y)
        moveTo(x, y - reach)
        lineTo(x, y + reach)
    }

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Android no longer asks")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The radius of the sheet, and the room at the sides of all. */
internal const val CORNER = 16f
private const val SIDE = 16f

/** The picture, the two signs, the spaces between all and some room for a double tap. */
private const val BESIDE_NAME = 16f + 36f + 8.5f + 16f + 32f + 48f + 56f
