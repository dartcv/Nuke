package me.dartcv.nuke.protocol.codec

import java.math.BigInteger
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Messages as JSON for people and MCP clients (docs/08 section 3.5): field numbers are the keys, a repeated field is an
 * array. The order among different fields and needlessly long varints are not kept.
 */
object ProtoJson {
    enum class Mode {
        /** Length-delimited fields stay bytes, so [decode] gets the same values back. */
        STRICT,

        /** Shows them as text or as messages where they look like it. */
        LENIENT,
    }

    fun encode(message: ProtoMessage, mode: Mode): JSONObject = Encoder(mode).encode(message, ProtoLimits.DEFAULT.maxDepth)

    private class Encoder(private val mode: Mode) {
        /** Fields that may still be guessed inside of bytes, for the message as a whole. */
        private var budget = ProtoLimits.DEFAULT.maxNodes

        fun encode(message: ProtoMessage, depth: Int): JSONObject = JSONObject().apply {
            for ((number, fields) in message.fields.groupBy { it.number }) {
                val values = fields.map { encode(it.value, depth) }
                put(number.toString(), values.singleOrNull() ?: JSONArray(values))
            }
        }

        private fun encode(value: ProtoValue, depth: Int): Any = when (value) {
            // Many readers of JSON keep numbers as doubles.
            is ProtoValue.Varint -> if (value.value in -EXACT..EXACT) value.value else wrap(VARINT, value.value.toString())
            is ProtoValue.Fixed32 -> wrap(FIXED32, value.value)
            is ProtoValue.Fixed64 -> wrap(FIXED64, value.value.toString())
            is ProtoValue.Group -> wrap(GROUP, encode(value.message, depth - 1))
            is ProtoValue.Bytes -> (if (mode == Mode.LENIENT) text(value.value) ?: nested(value.value, depth - 1) else null) ?: wrap(HEX, hex(value.value))
        }

        private fun wrap(key: String, value: Any) = JSONObject().put(key, value)

        private fun text(bytes: ByteArray): String? = try {
            bytes.decodeToString(throwOnInvalidSequence = true).takeIf { s -> s.none { it.isISOControl() && it !in "\n\r\t" } }
        } catch (_: CharacterCodingException) {
            null
        }

        private fun nested(bytes: ByteArray, depth: Int): JSONObject? = if (depth <= 0) null else try {
            val message = ProtoMessage.parse(bytes, ProtoLimits(maxDepth = depth, maxNodes = budget))
            budget -= count(message)
            encode(message, depth)
        } catch (_: ProtoException) {
            null
        }

        private fun count(message: ProtoMessage): Int = message.fields.sumOf { 1 + ((it.value as? ProtoValue.Group)?.let { g -> count(g.message) } ?: 0) }
    }

    /** The message with its fields in ascending order. Throws IllegalArgumentException that starts with the path of the problem. */
    fun decode(json: JSONObject): ProtoMessage = message(json, "$", 1)

    private fun message(json: JSONObject, path: String, depth: Int): ProtoMessage {
        if (depth > ProtoLimits.DEFAULT.maxDepth) fail(path, "too deep")
        val fields = json.keys().asSequence().map { key ->
            val number = key.toIntOrNull()?.takeIf { it in 1..WireType.MAX_FIELD && it.toString() == key } ?: fail("$path.${key.take(32)}", "not a field number")
            number to json.get(key)
        }.sortedBy { it.first }.flatMap { (number, value) ->
            val at = "$path.$number"
            val values = if (value is JSONArray) (0 until value.length()).map { value(value.get(it), "$at[$it]", depth) } else listOf(value(value, at, depth))
            values.map { ProtoField(number, it) }
        }
        return ProtoMessage(fields.toList())
    }

    private fun value(json: Any, path: String, depth: Int): ProtoValue = when (json) {
        is Boolean -> ProtoValue.Varint(if (json) 1 else 0)
        is String -> ProtoValue.Bytes(
            try {
                json.encodeToByteArray(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                fail(path, "half of a surrogate pair")
            },
        )
        is Int, is Long, is BigInteger -> ProtoValue.Varint(long(json, path))
        is JSONObject -> {
            val key = json.keys().asSequence().firstOrNull { it.startsWith("$") }
            when {
                key == null -> ProtoValue.Bytes(message(json, path, depth + 1).encode())
                json.length() != 1 -> fail(path, "$key must be alone")
                else -> wrapped(key, json.get(key), path, depth)
            }
        }
        else -> fail(path, "expected an integer, a boolean, a string or an object")
    }

    private fun wrapped(key: String, value: Any, path: String, depth: Int): ProtoValue = when (key) {
        VARINT -> ProtoValue.Varint(long(value, path))
        FIXED32 -> ProtoValue.Fixed32(long(value, path).also { if (it !in Int.MIN_VALUE..0xFFFFFFFFL) fail(path, "does not fit in 32 bits") }.toInt())
        FIXED64 -> ProtoValue.Fixed64(long(value, path))
        HEX -> ProtoValue.Bytes(unhex(value as? String ?: fail(path, "$key must be a string")) ?: fail(path, "malformed hex"))
        BASE64 -> ProtoValue.Bytes(
            try {
                Base64.getDecoder().decode(value as? String ?: fail(path, "$key must be a string"))
            } catch (_: IllegalArgumentException) {
                fail(path, "malformed base64")
            },
        )
        GROUP -> ProtoValue.Group(message(value as? JSONObject ?: fail(path, "$key must be an object"), path, depth + 1))
        else -> fail(path, "unknown kind of value ${key.take(32)}")
    }

    /** Signed or unsigned, as a number or as text. */
    private fun long(value: Any, path: String): Long {
        val n = when (value) {
            is Int, is Long -> BigInteger.valueOf((value as Number).toLong())
            is BigInteger -> value
            is String -> value.takeIf { it.length <= 20 }?.toBigIntegerOrNull()
            else -> null
        } ?: fail(path, "expected an integer")
        if (n < MIN || n > MAX) fail(path, "does not fit in 64 bits")
        return n.toLong()
    }

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) append(DIGITS[b.toInt() shr 4 and 15]).append(DIGITS[b.toInt() and 15])
    }

    private fun unhex(text: String): ByteArray? {
        if (text.length % 2 != 0) return null
        return ByteArray(text.length / 2) {
            val high = digit(text[2 * it])
            val low = digit(text[2 * it + 1])
            if (high < 0 || low < 0) return null
            (high shl 4 or low).toByte()
        }
    }

    private fun digit(c: Char): Int = DIGITS.indexOf(if (c in 'A'..'F') c + 32 else c)

    private fun fail(path: String, problem: String): Nothing = throw IllegalArgumentException("$path: $problem")

    private const val EXACT = 1L shl 53
    private const val DIGITS = "0123456789abcdef"
    private val MIN = BigInteger.valueOf(Long.MIN_VALUE)
    private val MAX = BigInteger.ONE.shiftLeft(64) - BigInteger.ONE
    private const val VARINT = "\$varint"
    private const val FIXED32 = "\$fixed32"
    private const val FIXED64 = "\$fixed64"
    private const val HEX = "\$hex"
    private const val BASE64 = "\$base64"
    private const val GROUP = "\$group"
}
