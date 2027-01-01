package me.dartcv.nuke.protocol.codec

import java.io.ByteArrayOutputStream

/** Writes the protobuf wire format. Not thread-safe. */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long) = apply {
        tag(field, WireType.VARINT)
        raw(value)
    }

    fun fixed32(field: Int, value: Int) = apply {
        tag(field, WireType.FIXED32)
        little(value.toLong(), 4)
    }

    fun fixed64(field: Int, value: Long) = apply {
        tag(field, WireType.FIXED64)
        little(value, 8)
    }

    fun bytes(field: Int, value: ByteArray) = apply {
        tag(field, WireType.BYTES)
        raw(value.size.toLong())
        out.write(value, 0, value.size)
    }

    fun string(field: Int, value: String) = bytes(field, value.toByteArray())

    /** [content] is an encoded message. */
    fun group(field: Int, content: ByteArray) = apply {
        tag(field, WireType.GROUP)
        out.write(content, 0, content.size)
        tag(field, WireType.END_GROUP)
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    /** [width] keeps a varint that was longer than it had to be. */
    internal fun tag(field: Int, type: Int, width: Int = 0) {
        require(field in 1..WireType.MAX_FIELD) { "There is no field $field" }
        raw(field.toLong() shl 3 or type.toLong(), width)
    }

    internal fun raw(value: Long, width: Int = 0) {
        var rest = value
        var count = 1
        while (rest and 0x7F.inv() != 0L || count < width) {
            out.write((rest and 0x7F or 0x80).toInt())
            rest = rest ushr 7
            count++
        }
        out.write(rest.toInt())
    }

    internal fun write(value: ByteArray) = out.write(value, 0, value.size)

    internal fun little(value: Long, size: Int) = repeat(size) { out.write((value ushr (8 * it)).toInt() and 0xFF) }

    companion object {
        /** For sint32 and sint64. */
        fun zigzag(value: Long): Long = value shl 1 xor (value shr 63)
    }
}

internal object WireType {
    const val VARINT = 0
    const val FIXED64 = 1
    const val BYTES = 2
    const val GROUP = 3
    const val END_GROUP = 4
    const val FIXED32 = 5
    const val MAX_FIELD = 536_870_911
}
