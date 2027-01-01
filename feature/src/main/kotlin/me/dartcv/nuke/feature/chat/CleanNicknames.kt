package me.dartcv.nuke.feature.chat

import android.text.SpannableStringBuilder
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Shows the names above messages in groups without characters that disturb the line, and no longer than the user wants. */
@Feature(id = "chat.clean_nicknames", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.SetName::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class])
object CleanNicknames : FeatureEntry {
    val clean = boolOption(default = true)

    /** 0 for names of any length. */
    val longest = intOption(default = 0, range = 0..100)

    /** More accents than this on one letter reach into the lines above and below. */
    private const val ACCENTS = 2
    private const val JOINER = 0x200D

    override fun FeatureScope.install() {
        before(ChatScreenQueries.SetName) {
            val name = args[1] as CharSequence? ?: return@before
            val changed = SpannableStringBuilder(name)
            if (config[clean]) for (range in disturbing(name).asReversed()) changed.delete(range.first, range.last + 1)
            val end = endOf(changed, config[longest])
            if (end < changed.length) changed.replace(end, changed.length, "…")
            // Somebody whose name has nothing else would be nobody.
            if (changed.isNotBlank()) args[1] = changed
        }
        refillRowsOnChange()
    }

    /** Where [name] has control characters, those that change the direction of the text or take no place, and piles of accents. */
    internal fun disturbing(name: CharSequence): List<IntRange> = buildList {
        var accents = 0
        var at = 0
        while (at < name.length) {
            val code = Character.codePointAt(name, at)
            val end = at + Character.charCount(code)
            val type = Character.getType(code).toByte()
            accents = if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK) accents + 1 else 0
            val disturbs = when (type) {
                Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true
                // Emoji are made of several with the joiner, and flags end in characters beyond the first 65536.
                Character.FORMAT -> code <= 0xFFFF && !(code == JOINER && at > 0 && (name[at - 1].isLowSurrogate() || name[at - 1] == '\uFE0F'))
                else -> accents > ACCENTS
            }
            if (disturbs) add(at until end)
            at = end
        }
    }

    /** Where to cut [name] so that no more than [longest] characters are left, with those outside the first 65536 counted as one. */
    internal fun endOf(name: CharSequence, longest: Int): Int =
        if (longest == 0 || Character.codePointCount(name, 0, name.length) <= longest) name.length else Character.offsetByCodePoints(name, 0, longest)
}
