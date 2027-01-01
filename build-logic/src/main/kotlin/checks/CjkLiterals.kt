package checks

enum class SourceLanguage {
    KOTLIN, JAVA, TYPESCRIPT;

    companion object {
        fun of(fileName: String): SourceLanguage? = when (fileName.substringAfterLast('.', "")) {
            "kt" -> KOTLIN
            "java" -> JAVA
            "ts", "tsx" -> TYPESCRIPT
            else -> null
        }
    }
}

/** [line] counts from 1; [text] is the whole line, trimmed. */
data class CjkFinding(val line: Int, val text: String)

/** Finds CJK text outside comments, so user-visible text cannot bypass :i18n. */
object CjkLiterals {
    const val IGNORE_MARKER = "i18n-ignore"

    private val SCRIPTS = setOf(
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL, Character.UnicodeScript.BOPOMOFO,
    )
    private val BLOCKS = setOf(
        Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION, Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS,
    )

    fun isCjk(codePoint: Int): Boolean =
        Character.isValidCodePoint(codePoint) &&
            (Character.UnicodeScript.of(codePoint) in SCRIPTS || Character.UnicodeBlock.of(codePoint) in BLOCKS)

    private enum class State { CODE, LINE_COMMENT, BLOCK_COMMENT, STRING, RAW_STRING, CHAR, SINGLE_QUOTED, TEMPLATE }

    fun scan(source: String, language: SourceLanguage): List<CjkFinding> {
        val lines = splitLines(source)
        val flagged = sortedSetOf<Int>()
        var state = State.CODE
        var depth = 0
        var line = 1
        var i = 0

        fun at(offset: Int): Char? = source.getOrNull(i + offset)
        fun startsWith(s: String) = source.startsWith(s, i)

        while (i < source.length) {
            val c = source[i]

            // A newline is \r\n, \r or \n, and counts once.
            if (c == '\r' || c == '\n') {
                i += if (c == '\r' && at(1) == '\n') 2 else 1
                line++
                // Single-line literals cannot span lines; recover instead of misreading the rest of the file.
                if (state == State.LINE_COMMENT || state == State.STRING || state == State.CHAR || state == State.SINGLE_QUOTED) {
                    state = State.CODE
                }
                continue
            }

            val codePoint = source.codePointAt(i)
            val width = Character.charCount(codePoint)
            val inComment = state == State.LINE_COMMENT || state == State.BLOCK_COMMENT
            if (!inComment && isCjk(codePoint)) flagged += line

            when (state) {
                State.CODE -> when {
                    startsWith("//") -> { state = State.LINE_COMMENT; i += 2; continue }
                    startsWith("/*") -> { state = State.BLOCK_COMMENT; depth = 1; i += 2; continue }
                    language != SourceLanguage.TYPESCRIPT && startsWith("\"\"\"") -> { state = State.RAW_STRING; i += 3; continue }
                    c == '"' -> state = State.STRING
                    c == '\'' -> state = if (language == SourceLanguage.TYPESCRIPT) State.SINGLE_QUOTED else State.CHAR
                    c == '`' && language == SourceLanguage.TYPESCRIPT -> state = State.TEMPLATE
                }
                State.LINE_COMMENT -> Unit
                State.BLOCK_COMMENT -> when {
                    language == SourceLanguage.KOTLIN && startsWith("/*") -> { depth++; i += 2; continue }
                    startsWith("*/") -> {
                        depth--
                        if (depth == 0) state = State.CODE
                        i += 2
                        continue
                    }
                }
                State.STRING, State.CHAR, State.SINGLE_QUOTED, State.TEMPLATE -> {
                    val close = when (state) {
                        State.STRING -> '"'
                        State.TEMPLATE -> '`'
                        else -> '\''
                    }
                    if (c == '\\') {
                        // Skip the escaped character, unless it is a newline, which the loop must count.
                        val next = at(1)
                        i += if (next == null || next == '\r' || next == '\n') 1 else 1 + Character.charCount(source.codePointAt(i + 1))
                        continue
                    }
                    if (c == close) state = State.CODE
                }
                State.RAW_STRING -> {
                    if (language == SourceLanguage.JAVA && c == '\\') {
                        val next = at(1)
                        i += if (next == null || next == '\r' || next == '\n') 1 else 2
                        continue
                    }
                    if (startsWith("\"\"\"")) {
                        // A Kotlin raw string may end with extra quotes; the last three close it.
                        var end = i + 3
                        while (end < source.length && source[end] == '"') end++
                        state = State.CODE
                        i = end
                        continue
                    }
                }
            }
            i += width
        }

        return flagged
            .filter { it <= lines.size && IGNORE_MARKER !in lines[it - 1] }
            .map { CjkFinding(it, lines[it - 1].trim()) }
    }

    private fun splitLines(source: String): List<String> = source.split(Regex("\r\n|\r|\n"))
}
