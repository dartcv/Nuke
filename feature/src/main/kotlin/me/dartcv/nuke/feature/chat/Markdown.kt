package me.dartcv.nuke.feature.chat

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.chat.MarkdownParts.Style
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Shows texts that are written in Markdown with bold parts, headings, lists and code instead of the marks. */
@Feature(id = "chat.markdown", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        ChatScreenQueries.MessageText::class, ChatScreenQueries.GetText::class, ChatScreenQueries.SetText::class,
    ],
)
object Markdown : FeatureEntry {
    /** Headings are larger than the text, not only bold. */
    val largeHeadings = boolOption(default = true)

    private const val CODE_BACKGROUND = 0x26808080

    override fun FeatureScope.install() {
        val texts = MessageTexts(this)
        val done = WeakHashMap<View, CharSequence>()
        watchRows { row ->
            val view = texts.viewOf(row) ?: return@watchRows
            val text = texts.read(view)
            // WeChat fills a row again when only the state of its message changed, and the text may still be this one.
            if (text === done[view]) return@watchRows
            done.remove(view)
            val parts = MarkdownParts.of(text.toString()) ?: return@watchRows
            texts.write(view, render(text, parts, config[largeHeadings]))
            done[view] = texts.read(view)
        }
    }

    private fun render(text: CharSequence, parts: MarkdownParts, largeHeadings: Boolean) = SpannableStringBuilder(text).apply {
        fun look(range: IntRange, vararg spans: Any) = spans.forEach { setSpan(it, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        fun heading(range: IntRange, size: Float) {
            look(range, StyleSpan(Typeface.BOLD))
            if (largeHeadings) look(range, RelativeSizeSpan(size))
        }
        for ((style, range) in parts.styles) when (style) {
            Style.BOLD -> look(range, StyleSpan(Typeface.BOLD))
            Style.ITALIC -> look(range, StyleSpan(Typeface.ITALIC))
            Style.STRIKE -> look(range, StrikethroughSpan())
            Style.CODE, Style.CODE_BLOCK -> look(range, TypefaceSpan("monospace"), BackgroundColorSpan(CODE_BACKGROUND))
            Style.HEADING_1 -> heading(range, 1.4f)
            Style.HEADING_2 -> heading(range, 1.25f)
            Style.HEADING_3 -> heading(range, 1.1f)
        }
        for (edit in parts.edits.asReversed()) replace(edit.range.first, edit.range.last + 1, edit.text)
    }
}
