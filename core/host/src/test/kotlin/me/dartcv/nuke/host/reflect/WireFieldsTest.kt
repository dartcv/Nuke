package me.dartcv.nuke.host.reflect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WireFieldsTest {
    /** Reads one field, as WeChat's classes do. */
    @Suppress("unused")
    class Comment {
        @JvmField var a: String? = null
        @JvmField var b = 0
        @JvmField val c = ArrayList<String>()
        @JvmField var d = 0L
        @JvmField val isSet = BooleanArray(2)

        fun parseFrom(bytes: ByteArray): Comment {
            if (bytes.isEmpty()) return this
            val long = bytes[0] < 0
            val tag = if (long) (bytes[0].toInt() and 0x7F) or (bytes[1].toInt() shl 7) else bytes[0].toInt()
            val rest = bytes.drop(if (long) 2 else 1)
            when (tag) {
                1 shl 3 or 2 -> a = rest.drop(1).toByteArray().decodeToString()
                7 shl 3 -> b = rest[0].toInt()
                5 shl 3 or 2 -> c += rest.drop(1).toByteArray().decodeToString()
                31 shl 3 -> d = rest[0].toLong()
            }
            return this
        }
    }

    private val fields = WireFields(Comment::class.java)

    @Test fun findsFieldsByTheirNumbers() {
        assertEquals("a", fields.bytes(1).name)
        assertEquals("c", fields.bytes(5).name)
        assertEquals("b", fields.number(7).name)
        assertEquals("d", fields.number(31).name)
    }

    @Test fun aNumberThatIsGoneIsNoGuess() {
        assertThrows(NoSuchFieldException::class.java) { fields.number(8) }
    }

    @Test fun reads() = assertEquals("me", (fields.parse(byteArrayOf(10, 2) + "me".toByteArray()) as Comment).a)
}
