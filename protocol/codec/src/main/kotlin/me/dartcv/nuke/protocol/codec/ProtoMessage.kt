package me.dartcv.nuke.protocol.codec

/**
 * A value as it is on the wire; nothing is guessed. The widths are 0 unless a varint was longer than it had to be, and
 * exist so that a message can be written back byte for byte.
 */
sealed interface ProtoValue {
    data class Varint(val value: Long, val width: Int = 0) : ProtoValue
    data class Fixed32(val value: Int) : ProtoValue
    data class Fixed64(val value: Long) : ProtoValue

    /** A string, bytes, a packed list or a message: the wire does not tell. */
    class Bytes(val value: ByteArray, val lengthWidth: Int = 0) : ProtoValue {
        override fun equals(other: Any?) = other is Bytes && value.contentEquals(other.value) && lengthWidth == other.lengthWidth
        override fun hashCode() = value.contentHashCode()
        override fun toString() = "Bytes(${value.size})"
    }

    data class Group(val message: ProtoMessage, val endWidth: Int = 0) : ProtoValue
}

data class ProtoField(val number: Int, val value: ProtoValue, val tagWidth: Int = 0)

/** A message without its .proto: the fields in the order they came. */
data class ProtoMessage(val fields: List<ProtoField>) {
    fun all(number: Int): List<ProtoValue> = fields.filter { it.number == number }.map { it.value }
    fun first(number: Int): ProtoValue? = fields.firstOrNull { it.number == number }?.value

    /** The one that counts when a field that is not repeated occurs twice. */
    fun last(number: Int): ProtoValue? = fields.lastOrNull { it.number == number }?.value

    fun long(number: Int): Long? = (last(number) as? ProtoValue.Varint)?.value
    fun bytes(number: Int): ByteArray? = (last(number) as? ProtoValue.Bytes)?.value

    /** Null when the field is missing or not a message. */
    fun message(number: Int): ProtoMessage? = when (val value = last(number)) {
        is ProtoValue.Group -> value.message
        is ProtoValue.Bytes -> try {
            parse(value.value)
        } catch (_: ProtoException) {
            null
        }
        else -> null
    }

    fun encode(): ByteArray = ProtoWriter().also(::writeTo).toByteArray()

    private fun writeTo(w: ProtoWriter) {
        for ((number, value, tagWidth) in fields) when (value) {
            is ProtoValue.Varint -> {
                w.tag(number, WireType.VARINT, tagWidth)
                w.raw(value.value, value.width)
            }
            is ProtoValue.Fixed32 -> {
                w.tag(number, WireType.FIXED32, tagWidth)
                w.little(value.value.toLong(), 4)
            }
            is ProtoValue.Fixed64 -> {
                w.tag(number, WireType.FIXED64, tagWidth)
                w.little(value.value, 8)
            }
            is ProtoValue.Bytes -> {
                w.tag(number, WireType.BYTES, tagWidth)
                w.raw(value.value.size.toLong(), value.lengthWidth)
                w.write(value.value)
            }
            is ProtoValue.Group -> {
                w.tag(number, WireType.GROUP, tagWidth)
                value.message.writeTo(w)
                w.tag(number, WireType.END_GROUP, value.endWidth)
            }
        }
    }

    companion object {
        /** Throws [ProtoException] for anything that is not one whole message within [limits]. */
        fun parse(bytes: ByteArray, limits: ProtoLimits = ProtoLimits.DEFAULT): ProtoMessage = Parser(bytes, limits).message(1, 0).first
    }

    private class Parser(bytes: ByteArray, private val limits: ProtoLimits) {
        private val reader = ProtoReader(bytes, limits)
        private var nodes = 0
        private var width = 0

        /** A varint; [width] is then its length if it was too long, else 0. */
        private fun varint(): Long {
            val start = reader.position
            val value = reader.varint()
            val length = reader.position - start
            val needed = maxOf(1, (64 - value.countLeadingZeroBits() + 6) / 7)
            width = if (length > needed) length else 0
            return value
        }

        /** Up to the end of the input, or of [group] unless that is 0. Also returns the width of the closing tag. */
        fun message(depth: Int, group: Int): Pair<ProtoMessage, Int> {
            if (depth > limits.maxDepth) throw ProtoException(reader.position, "Deeper than ${limits.maxDepth} levels")
            val fields = ArrayList<ProtoField>()
            while (!reader.isAtEnd) {
                val start = reader.position
                val tag = varint()
                val tagWidth = width
                val number = tag ushr 3
                if (number !in 1..WireType.MAX_FIELD) throw ProtoException(start, "Field number out of range")
                val type = (tag and 7).toInt()
                if (type == WireType.END_GROUP) {
                    if (number != group.toLong()) throw ProtoException(start, "Unexpected end of group $number")
                    return ProtoMessage(fields) to tagWidth
                }
                if (++nodes > limits.maxNodes) throw ProtoException(start, "More than ${limits.maxNodes} fields")
                val value = when (type) {
                    WireType.VARINT -> varint().let { ProtoValue.Varint(it, width) }
                    WireType.FIXED64 -> ProtoValue.Fixed64(reader.fixed64())
                    WireType.BYTES -> varint().let { ProtoValue.Bytes(reader.bytes(it), width) }
                    WireType.GROUP -> message(depth + 1, number.toInt()).let { (message, end) -> ProtoValue.Group(message, end) }
                    WireType.FIXED32 -> ProtoValue.Fixed32(reader.fixed32())
                    else -> throw ProtoException(start, "Unknown wire type $type")
                }
                fields += ProtoField(number.toInt(), value, tagWidth)
            }
            if (group != 0) throw ProtoException(reader.position, "Group $group has no end")
            return ProtoMessage(fields) to 0
        }
    }
}
