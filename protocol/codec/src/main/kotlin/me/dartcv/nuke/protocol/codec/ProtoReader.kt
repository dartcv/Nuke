package me.dartcv.nuke.protocol.codec

/** [offset] is where the input stopped making sense. */
class ProtoException(val offset: Int, problem: String) : Exception("$problem at byte $offset")

/** Input beyond these is refused as a whole. [maxDepth] counts the outermost message; [maxNodes] counts fields. */
class ProtoLimits(val maxBytes: Int = 1024 * 1024, val maxDepth: Int = 32, val maxNodes: Int = 16_384) {
    companion object {
        val DEFAULT = ProtoLimits()
    }
}

/** Reads the protobuf wire format from [bytes]. Not thread-safe. Everything throws [ProtoException]. */
class ProtoReader(private val bytes: ByteArray, limits: ProtoLimits) {
    var position = 0
        private set

    val isAtEnd: Boolean get() = position == bytes.size

    init {
        if (bytes.size > limits.maxBytes) throw ProtoException(limits.maxBytes, "More than ${limits.maxBytes} bytes")
    }

    fun varint(): Long {
        val start = position
        var result = 0L
        for (i in 0 until 10) {
            if (isAtEnd) throw ProtoException(start, "Truncated varint")
            val b = bytes[position++].toInt()
            if (i == 9 && b and 0xFF > 1) throw ProtoException(start, "Varint over 64 bits")
            result = result or ((b and 0x7F).toLong() shl (7 * i))
            if (b >= 0) return result
        }
        throw ProtoException(start, "Varint over 64 bits")
    }

    fun fixed32(): Int = little(4).toInt()
    fun fixed64(): Long = little(8)

    /** The bytes of a length-delimited field, without its length. */
    fun bytes(length: Long): ByteArray {
        if (length < 0 || length > bytes.size - position) throw ProtoException(position, "Length $length goes past the end")
        return bytes.copyOfRange(position, position + length.toInt()).also { position += it.size }
    }

    private fun little(size: Int): Long {
        if (bytes.size - position < size) throw ProtoException(position, "Truncated fixed value")
        var result = 0L
        repeat(size) { result = result or ((bytes[position++].toLong() and 0xFF) shl (8 * it)) }
        return result
    }

    companion object {
        fun unzigzag(value: Long): Long = value ushr 1 xor -(value and 1)
    }
}
