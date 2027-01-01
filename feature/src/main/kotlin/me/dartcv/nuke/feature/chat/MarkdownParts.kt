package me.dartcv.nuke.feature.chat

/**
 * What a text in Markdown has: [styles] says which parts look different, [edits] what goes or is replaced. All places are those
 * in the text as it was written. Chats are full of stars, lines and tildes that mean nothing, so whatever is in doubt stays text.
 */
internal class MarkdownParts(val styles: List<Styled>, val edits: List<Edit>) {
    enum class Style { BOLD, ITALIC, STRIKE, CODE, CODE_BLOCK, HEADING_1, HEADING_2, HEADING_3 }

    data class Styled(val style: Style, val range: IntRange)
    data class Edit(val range: IntRange, val text: String = "")

    private class Parser(private val text: String) {
        private val styles = ArrayList<Styled>()
        private val edits = ArrayList<Edit>()

        /** Characters that are marks already, or in which nothing is a mark. */
        private val taken = BooleanArray(text.length)

        fun parse(): MarkdownParts {
            blocks()
            for (match in CODE.findAll(text)) mark(match, 1, Style.CODE, closes = true)
            for (match in LINK.findAll(text)) link(match)
            for (match in ADDRESS.findAll(text)) taken.fill(true, match.range.first, match.range.last + 1)
            for (match in HEADING.findAll(text)) heading(match)
            for (match in BULLET.findAll(text)) bullet(match.groups[1]!!.range.first)
            for (match in BOLD_ITALIC.findAll(text)) mark(match, 3, Style.BOLD, Style.ITALIC)
            for (regex in BOLD) for (match in regex.findAll(text)) mark(match, 2, Style.BOLD)
            for (match in STRIKE.findAll(text)) mark(match, 2, Style.STRIKE)
            for (regex in ITALIC) for (match in regex.findAll(text)) mark(match, 1, Style.ITALIC)
            return MarkdownParts(styles, edits.sortedBy { it.range.first })
        }

        private fun blocks() {
            for (match in BLOCK.findAll(text)) {
                val inside = match.groups[1]!!.range
                styles += Styled(Style.CODE_BLOCK, inside)
                edits += Edit(match.range.first until inside.first)
                if (inside.last < match.range.last) edits += Edit(inside.last + 1..match.range.last)
                taken.fill(true, match.range.first, match.range.last + 1)
            }
        }

        /** [match] begins and ends with [width] marks. With [closes] nothing within it is a mark either. */
        private fun mark(match: MatchResult, width: Int, vararg looks: Style, closes: Boolean = false) {
            val range = match.range
            val marks = listOf(range.first until range.first + width, range.last + 1 - width..range.last)
            val inside = range.first + width..range.last - width
            if (marks.any { it.any(taken::get) } || inside.none { text[it].isLetterOrDigit() }) return
            for (look in looks) styles += Styled(look, inside)
            for (mark in marks) edits += Edit(mark)
            for (used in if (closes) listOf(range) else marks) taken.fill(true, used.first, used.last + 1)
        }

        /** The address stays in sight behind the label: others write these, and WeChat makes it a link that can be tapped. */
        private fun link(match: MatchResult) {
            if (match.range.any(taken::get)) return
            val label = match.groups[1]!!.range
            edits += Edit(match.range.first until label.first)
            edits += Edit(label.last + 1 until match.groups[2]!!.range.first, " (")
            taken[match.range.first] = true
            taken.fill(true, label.last + 1, match.range.last + 1)
        }

        private fun heading(match: MatchResult) {
            val (marks, title) = listOf(match.groups[1]!!.range, match.groups[2]!!.range)
            if (taken[marks.first]) return
            styles += Styled(listOf(Style.HEADING_1, Style.HEADING_2).getOrElse(match.groups[1]!!.value.trim().length - 1) { Style.HEADING_3 }, title)
            edits += Edit(marks)
            taken.fill(true, marks.first, marks.last + 1)
        }

        private fun bullet(at: Int) {
            if (taken[at]) return
            edits += Edit(at..at, "•")
            taken[at] = true
        }
    }

    companion object {
        private const val WORD = "A-Za-z0-9"
        private val BLOCK = Regex("^```[^`\\n]*\\n([\\s\\S]+?)(?:\\n```[ \\t]*$|```[ \\t]*$)", RegexOption.MULTILINE)
        private val CODE = Regex("(?<!`)`[^`\\n]+`(?!`)")
        private val LINK = Regex("\\[([^\\[\\]\\n]+)]\\((https?://[^\\s()]+)\\)")
        private val ADDRESS = Regex("https?://[^\\s\\u4E00-\\u9FFF]+")
        private val HEADING = Regex("^(#{1,6} +)(\\S.*)$", RegexOption.MULTILINE)
        private val BULLET = Regex("^[ \\t]*([-*+]) +\\S", RegexOption.MULTILINE)
        private val BOLD_ITALIC = Regex("(?<!\\*)\\*{3}(?![\\s*])[^*\\n]+?(?<!\\s)\\*{3}(?!\\*)")
        private val BOLD = listOf(
            Regex("(?<!\\*)\\*\\*(?![\\s*])[^\\n]+?(?<![\\s*])\\*\\*(?!\\*)"),
            Regex("(?<![${WORD}_])__(?![\\s_])[^\\n]+?(?<![\\s_])__(?![${WORD}_])"),
        )

        /** Not after a letter: people end their sentences with tildes. */
        private val STRIKE = Regex("(?<![~\\p{L}\\p{N}])~~(?![\\s~])[^~\\n]+?(?<!\\s)~~(?!~)")
        private val ITALIC = listOf(
            Regex("(?<![*$WORD])\\*(?![\\s*])[^*\\n]+?(?<!\\s)\\*(?![*$WORD])"),
            Regex("(?<![${WORD}_])_(?![\\s_])[^_\\n]+?(?<!\\s)_(?![${WORD}_])"),
        )

        /** Null when there is nothing in [text] to show in another way. */
        fun of(text: String): MarkdownParts? = Parser(text).parse().takeUnless { it.styles.isEmpty() && it.edits.isEmpty() }
    }
}
