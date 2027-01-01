package me.dartcv.nuke.capability.codec

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads JSON from outside the module. Android's own parser accepts comments, unquoted text and repeated keys, and has
 * no limits; this one follows RFC 8259 and stops early. Whole numbers become Long, or BigInteger when they do not fit.
 */
object StrictJson {
    const val MAX_BYTES = 8 * 1024 * 1024
    const val MAX_DEPTH = 32
    const val MAX_VALUES = 16_384

    /** Throws [DecodeException] with the offset of the problem. */
    fun parseObject(text: String): JSONObject {
        if (isTooLong(text)) throw DecodeException("$", "is longer than $MAX_BYTES bytes")
        return Parser(text).document()
    }

    /** Counts the bytes of UTF-8 without making them, as a copy of a large text may not fit into WeChat's memory. */
    private fun isTooLong(text: String): Boolean {
        var bytes = 0L
        // Each half of a pair counts for two of its four bytes.
        for (c in text) bytes += if (c < '\u0080') 1 else if (c < '\u0800' || c.isSurrogate()) 2 else 3
        return bytes > MAX_BYTES
    }

    private class Parser(private val text: String) {
        private var at = 0
        private var values = 0

        fun document(): JSONObject {
            skipSpace()
            if (peek() != '{') fail("expected an object")
            val result = value(1) as JSONObject
            skipSpace()
            if (at != text.length) fail("unexpected text after the object")
            return result
        }

        private fun value(depth: Int): Any {
            if (++values > MAX_VALUES) fail("more than $MAX_VALUES values")
            return when (val c = peek()) {
                '{' -> nested(depth, ::readObject)
                '[' -> nested(depth, ::readArray)
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", JSONObject.NULL)
                else -> if (c == '-' || c in '0'..'9') number() else fail("expected a value")
            }
        }

        private fun nested(depth: Int, read: (Int) -> Any): Any {
            if (depth > MAX_DEPTH) fail("more than $MAX_DEPTH levels")
            at++
            skipSpace()
            return read(depth)
        }

        private fun readObject(depth: Int): JSONObject {
            val result = JSONObject()
            if (take('}')) return result
            while (true) {
                skipSpace()
                val start = at
                if (peek() != '"') fail("expected a key")
                val key = string()
                if (result.has(key)) fail("repeated key", start)
                skipSpace()
                if (!take(':')) fail("expected ':'")
                skipSpace()
                result.put(key, value(depth + 1))
                skipSpace()
                if (take('}')) return result
                if (!take(',')) fail("expected ',' or '}'")
            }
        }

        private fun readArray(depth: Int): JSONArray {
            val result = JSONArray()
            if (take(']')) return result
            while (true) {
                skipSpace()
                result.put(value(depth + 1))
                skipSpace()
                if (take(']')) return result
                if (!take(',')) fail("expected ',' or ']'")
            }
        }

        private fun string(): String {
            at++
            val result = StringBuilder()
            while (true) {
                val c = peek() ?: fail("unfinished string")
                at++
                when {
                    c == '"' -> return result.toString()
                    c == '\\' -> result.append(escape())
                    c < ' ' -> fail("control character in a string", at - 1)
                    else -> result.append(c)
                }
            }
        }

        private fun escape(): Char {
            val c = peek() ?: fail("unfinished string")
            at++
            return when (c) {
                '"', '\\', '/' -> c
                'b' -> '\b'
                'f' -> '\u000c'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    var code = 0
                    repeat(4) {
                        val digit = peek()?.takeIf { it < '\u0080' }?.digitToIntOrNull(16) ?: fail("expected four hexadecimal digits")
                        code = code * 16 + digit
                        at++
                    }
                    code.toChar()
                }
                else -> fail("unknown escape", at - 1)
            }
        }

        private fun number(): Any {
            val match = NUMBER.matchAt(text, at) ?: fail("malformed number")
            val start = at
            at = match.range.last + 1
            if (peek().let { it != null && (it.isLetterOrDigit() || it == '.' || it == '+' || it == '-') }) fail("malformed number", start)
            val digits = match.value
            val isWhole = match.groups[1] == null && match.groups[2] == null
            if (isWhole) digits.toLongOrNull()?.let { return it }
            // Android's JSONObject refuses every number whose double value is infinite.
            val double = digits.toDouble()
            if (double.isInfinite()) fail("number is too large", start)
            return if (isWhole) digits.toBigInteger() else double
        }

        private fun word(word: String, value: Any): Any {
            if (!text.startsWith(word, at)) fail("expected a value")
            at += word.length
            return value
        }

        private fun peek(): Char? = text.getOrNull(at)

        private fun take(c: Char): Boolean = (peek() == c).also { if (it) at++ }

        private fun skipSpace() {
            while (at < text.length && text[at] in " \t\r\n") at++
        }

        private fun fail(problem: String, offset: Int = at): Nothing = throw DecodeException("$", "$problem at offset $offset")
    }

    // Possessive, so that a long run of digits needs no stack.
    private val NUMBER = Regex("-?(?:0|[1-9][0-9]*+)(\\.[0-9]++)?([eE][+-]?[0-9]++)?")
}
