package me.dartcv.nuke.protocol.codec

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtoMessageTest {
    private fun hex(text: String) = text.filterNot { it == ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun parse(text: String, limits: ProtoLimits = ProtoLimits.DEFAULT) = ProtoMessage.parse(hex(text), limits)

    @Test fun knownBytes() {
        // The examples of the protobuf encoding guide.
        assertEquals(listOf(ProtoField(1, ProtoValue.Varint(150))), parse("08 96 01").fields)
        assertEquals("testing", (parse("12 07 74 65 73 74 69 6e 67").first(2) as ProtoValue.Bytes).value.decodeToString())
        assertEquals(listOf(3L, 270L, 86942L), ProtoReader(hex("03 8e 02 9e a7 05"), ProtoLimits.DEFAULT).let { r -> List(3) { r.varint() } })
        assertEquals(ProtoValue.Fixed32(1), parse("0d 01 00 00 00").first(1))
        assertEquals(ProtoValue.Fixed64(-2), parse("09 fe ff ff ff ff ff ff ff").first(1))
        assertEquals(ProtoValue.Varint(-1), parse("08 ff ff ff ff ff ff ff ff ff 01").first(1))
        val group = parse("0b 10 05 0c").first(1) as ProtoValue.Group
        assertEquals(ProtoValue.Varint(5), group.message.first(2))
        assertEquals(emptyList<ProtoField>(), parse("").fields)
        assertEquals(536_870_911, parse("f8 ff ff ff 0f 01").fields.single().number)
    }

    @Test fun writing() {
        val inner = ProtoWriter().varint(1, 150).toByteArray()
        val bytes = ProtoWriter().varint(1, -1).bytes(2, inner).string(3, "a").fixed32(4, 1).fixed64(5, 2).toByteArray()
        assertArrayEquals(hex("08 ffffffffffffffffff01 12 03 089601 1a 01 61 25 01000000 29 0200000000000000"), bytes)
        assertEquals(listOf(0L, 1L, 2L, 3L, -1L), listOf(0L, -1L, 1L, -2L, Long.MIN_VALUE).map { ProtoWriter.zigzag(it) })
        for (n in listOf(0L, -1L, 1L, Long.MIN_VALUE, Long.MAX_VALUE)) assertEquals(n, ProtoReader.unzigzag(ProtoWriter.zigzag(n)))
        assertThrows(IllegalArgumentException::class.java) { ProtoWriter().varint(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { ProtoWriter().varint(536_870_912, 1) }
    }

    @Test fun nothingIsLostOnTheWay() {
        // Longer varints than needed: in a value, in a tag, in a length.
        for (text in listOf("08 81 00", "88 00 01", "12 81 00 61", "0b 10 85 00 8c 00", "10 01 08 01 10 02")) {
            assertArrayEquals(text, hex(text), parse(text).encode())
        }
        val random = Random(7)
        repeat(300) {
            val bytes = message(random, 0)
            assertArrayEquals(bytes, ProtoMessage.parse(bytes).encode())
        }
    }

    private fun message(r: Random, depth: Int): ByteArray {
        val w = ProtoWriter()
        repeat(r.nextInt(6)) {
            val number = 1 + r.nextInt(if (r.nextBoolean()) 15 else 5000)
            when (r.nextInt(if (depth < 4) 5 else 4)) {
                0 -> w.varint(number, r.nextLong() shr r.nextInt(64))
                1 -> w.fixed32(number, r.nextInt())
                2 -> w.fixed64(number, r.nextLong())
                3 -> w.bytes(number, ByteArray(r.nextInt(200)).also(r::nextBytes))
                else -> if (r.nextBoolean()) w.bytes(number, message(r, depth + 1)) else w.group(number, message(r, depth + 1))
            }
        }
        return w.toByteArray()
    }

    @Test fun malformedInput() {
        val cases = mapOf(
            "truncated tag" to "80", "no value" to "08", "truncated varint" to "08 80", "varint of 11 bytes" to "08 80808080808080808080 01",
            "varint over 64 bits" to "08 ffffffffffffffffff 02", "field 0" to "00 01", "field over the maximum" to "80 80 80 80 10 01",
            "wire type 6" to "0e", "wire type 7" to "0f", "short fixed32" to "0d 01 00 00", "short fixed64" to "09 01", "length past the end" to "12 05 61",
            "huge length" to "12 ff ff ff ff 07", "negative length" to "12 ff ff ff ff ff ff ff ff ff 01", "group without end" to "0b 10 05",
            "end without group" to "0c", "end of another group" to "0b 14",
        )
        for ((name, text) in cases) {
            val e = assertThrows(name, ProtoException::class.java) { parse(text) }
            assertTrue(name, e.offset in 0..hex(text).size)
        }
        val random = Random(9)
        repeat(20_000) {
            val bytes = ByteArray(random.nextInt(24)).also(random::nextBytes)
            try {
                assertArrayEquals(bytes, ProtoMessage.parse(bytes).encode())
            } catch (_: ProtoException) {
            }
        }
    }

    @Test fun limits() {
        val small = ProtoLimits(maxBytes = 8, maxDepth = 2, maxNodes = 3)
        assertEquals(3, parse("08 01 08 01 08 01", small).fields.size)
        assertThrows(ProtoException::class.java) { parse("08 01 08 01 08 01 08 01", small) }
        assertThrows(ProtoException::class.java) { parse("08 01 08 01 08 01 08 01 08", small) }
        parse("0b 0b 0c 0c", ProtoLimits(maxDepth = 3))
        assertThrows(ProtoException::class.java) { parse("0b 0b 0b 0c 0c 0c", ProtoLimits(maxDepth = 3)) }
        assertThrows("no stack overflow", ProtoException::class.java) { ProtoMessage.parse(ByteArray(1_000_000) { 0x0b }) }
    }

    @Test fun reading() {
        val m = parse("08 01 08 02 12 02 08 05")
        assertEquals(ProtoValue.Varint(2), m.last(1))
        assertEquals(2, m.all(1).size)
        assertEquals(null, m.first(9))
        assertEquals(5L, m.message(2)?.long(1))
        assertEquals(2L, m.long(1))
        assertEquals(null, m.long(2))
    }
}
