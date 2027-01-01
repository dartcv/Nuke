package me.dartcv.nuke.host.reflect

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * The fields of [type], one of WeChat's protobuf messages, by their numbers. The numbers stay as they are, since the servers know them,
 * while the names of the fields change with every version. So WeChat's own reader gets a message in which one field is set, and the
 * field that is another one afterwards than in an empty message is it. Any thread.
 */
class WireFields(private val type: Class<*>) {
    // Some messages also note in an array of booleans which fields are set.
    private val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) || it.type == BooleanArray::class.java }.onEach { it.isAccessible = true }
    private val found = ConcurrentHashMap<Int, Field>()

    /** A String, bytes, a message or a list of these. */
    fun bytes(number: Int): Field = found.getOrPut(number) { find(number, LENGTH, byteArrayOf(0)) }

    /** An Int, a Long or a Boolean. */
    fun number(number: Int): Field = found.getOrPut(number) { find(number, VARINT, byteArrayOf(1)) }

    /** The message that [bytes] hold, as a new object. */
    fun parse(bytes: ByteArray): Any = type.getDeclaredConstructor().newInstance().also { Members.call(it, "parseFrom", bytes) }

    private fun find(number: Int, wireType: Int, value: ByteArray): Field {
        val empty = parse(ByteArray(0))
        val filled = parse(tag(number, wireType) + value)
        val changed = fields.filter { it.get(empty) != it.get(filled) }
        return changed.singleOrNull() ?: throw NoSuchFieldException("${type.name} number $number: ${changed.size} fields")
    }

    private fun tag(number: Int, wireType: Int): ByteArray {
        val tag = number shl 3 or wireType
        return if (tag < 0x80) byteArrayOf(tag.toByte()) else byteArrayOf((tag and 0x7F or 0x80).toByte(), (tag ushr 7).toByte())
    }

    private companion object {
        const val VARINT = 0
        const val LENGTH = 2
    }
}
