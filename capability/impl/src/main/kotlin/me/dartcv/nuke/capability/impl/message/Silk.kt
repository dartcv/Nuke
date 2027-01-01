package me.dartcv.nuke.capability.impl.message

/** A voice as WeChat keeps it: a header and packets of 20 ms. */
internal class Silk(val bytes: ByteArray, val lengthMs: Int) {
    companion object {
        const val PACKET_MS = 20

        /** As long as a voice can be that is spoken into WeChat. */
        const val MAX_PACKETS = 60_000 / PACKET_MS

        private const val HEADER = "#!SILK_V3"

        /** WeChat's own mark before the header. */
        private const val MARK: Byte = 2

        /** What [bytes] hold, as far as voices go; null when they are no SILK. Each packet starts with its size. */
        fun read(bytes: ByteArray): Silk? {
            val start = if (bytes.firstOrNull() == MARK) 1 else 0
            if (!bytes.startsWith(HEADER, start)) return null
            var end = start + HEADER.length
            var packets = 0
            while (packets < MAX_PACKETS && end + 2 <= bytes.size) {
                val next = end + 2 + (bytes[end].toInt() and 0xff) + ((bytes[end + 1].toInt() and 0xff) shl 8)
                // Other programs end the file with a size of -1.
                if (next == end + 2 || next > bytes.size) break
                end = next
                packets++
            }
            return if (packets == 0) null else Silk(byteArrayOf(MARK) + bytes.copyOfRange(start, end), packets * PACKET_MS)
        }

        private fun ByteArray.startsWith(text: String, at: Int) = size >= at + text.length && text.indices.all { this[at + it] == text[it].code.toByte() }
    }
}

/**
 * Brings sound to [TARGET] samples per second and one channel, each of the new samples the mean of the time it stands for. [put] gets them
 * and tells whether it wants more.
 */
internal class Resampler(rate: Int, private val channels: Int, private val put: (Short) -> Boolean) {
    /** How many old samples make a new one. */
    private val step = rate.toDouble() / TARGET
    private var missing = step
    private var sum = 0.0

    /** Takes [count] values, one per channel in turn; false when enough has been put. */
    fun add(count: Int, value: (Int) -> Short): Boolean {
        for (frame in 0 until count / channels) {
            val sample = (0 until channels).sumOf { value(frame * channels + it).toInt() } / channels.toDouble()
            var left = 1.0
            while (left >= missing) {
                left -= missing
                sum += sample * missing
                if (!put((sum / step).toInt().coerceIn(-32_768, 32_767).toShort())) return false
                sum = 0.0
                missing = step
            }
            sum += sample * left
            missing -= left
        }
        return true
    }

    companion object {
        const val TARGET = 16_000
    }
}
