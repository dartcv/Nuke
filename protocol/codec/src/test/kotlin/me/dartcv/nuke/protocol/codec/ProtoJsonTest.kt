package me.dartcv.nuke.protocol.codec

import java.util.Random
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtoJsonTest {
    private val nested = ProtoWriter().varint(1, 5).toByteArray()
    private fun strict(w: ProtoWriter) = ProtoJson.encode(ProtoMessage.parse(w.toByteArray()), ProtoJson.Mode.STRICT)
    private fun lenient(w: ProtoWriter) = ProtoJson.encode(ProtoMessage.parse(w.toByteArray()), ProtoJson.Mode.LENIENT)
    private fun same(expected: String, actual: JSONObject) = assertTrue("$actual", JSONObject(expected).similar(actual))
    private fun bytes(json: String) = ProtoJson.decode(JSONObject(json)).encode()

    @Test fun strictGuessesNothing() {
        val w = ProtoWriter().varint(1, 7).varint(1, 8).string(2, "hi").fixed32(3, -1).fixed64(4, Long.MIN_VALUE).bytes(5, nested).group(6, nested)
        same("""{"1":[7,8],"2":{"${'$'}hex":"6869"},"3":{"${'$'}fixed32":-1},"4":{"${'$'}fixed64":"-9223372036854775808"},"5":{"${'$'}hex":"0805"},"6":{"${'$'}group":{"1":5}}}""", strict(w))
    }

    @Test fun lenientReadsWhatIsSafeToRead() {
        same("""{"1":"hi","2":{"1":5},"3":{"${'$'}hex":"ff00"},"4":"","5":"\u4e2d\n"}""",
            lenient(ProtoWriter().string(1, "hi").bytes(2, nested).bytes(3, byteArrayOf(-1, 0)).string(4, "").string(5, "\u4e2d\n")))
        same("""{"1":"(1"}""", lenient(ProtoWriter().string(1, "(1"))) // also a valid message
        same("""{"1":{"${'$'}hex":"080580"}}""", lenient(ProtoWriter().bytes(1, nested + 0x80.toByte())))
        var deep = nested
        repeat(100) { deep = ProtoWriter().bytes(1, deep).toByteArray() }
        lenient(ProtoWriter().bytes(1, deep))
    }

    @Test fun guessingHasALimitInAll() {
        val part = ByteArray(10_000) { if (it % 2 == 0) 8 else 1 } // 5000 fields
        val json = lenient(ProtoWriter().bytes(1, part).bytes(2, part).bytes(3, part).bytes(4, part))
        assertEquals(listOf(true, true, true, false), listOf("1", "2", "3", "4").map { json.getJSONObject(it).has("1") })
        assertTrue(json.getJSONObject("4").has("\$hex"))
    }

    @Test fun strictTextReadsBack() {
        val random = Random(3)
        repeat(200) {
            val w = ProtoWriter()
            for (n in 1..5) repeat(random.nextInt(3)) {
                when (random.nextInt(5)) {
                    0 -> w.varint(n, random.nextLong())
                    1 -> w.fixed32(n, random.nextInt())
                    2 -> w.fixed64(n, random.nextLong())
                    3 -> w.bytes(n, ByteArray(random.nextInt(9)).also(random::nextBytes))
                    else -> w.group(n, nested)
                }
            }
            assertArrayEquals(w.toByteArray(), bytes(strict(w).toString()))
        }
    }

    @Test fun largeNumbersStayExact() {
        val limit = 1L shl 53
        same("""{"1":$limit,"2":{"${'$'}varint":"${limit + 1}"},"3":-1}""", strict(ProtoWriter().varint(1, limit).varint(2, limit + 1).varint(3, -1)))
        assertArrayEquals(ProtoWriter().varint(1, -1).varint(2, -1).toByteArray(), bytes("""{"1":{"${'$'}varint":"18446744073709551615"},"2":{"${'$'}varint":-1}}"""))
    }

    @Test fun peopleMayWriteItShorter() {
        val expected = ProtoWriter().varint(1, 1).string(2, "a").bytes(3, byteArrayOf(1, 2)).bytes(3, byteArrayOf(-1)).bytes(4, nested).varint(10, 0).toByteArray()
        assertArrayEquals("in the order of the fields", expected,
            bytes("""{"10":false,"4":{"1":5},"3":[{"${'$'}base64":"AQI="},{"${'$'}hex":"FF"}],"2":"a","1":true,"5":[]}"""))
        assertEquals(0, bytes("{}").size)
    }

    @Test fun mistakesAreLocated() {
        val cases = mapOf(
            """{"a":1}""" to "$.a", """{"0":1}""" to "$.0", """{"01":1}""" to "$.01", """{"536870912":1}""" to "$.536870912", """{"1":1.5}""" to "$.1",
            """{"1":null}""" to "$.1", """{"1":[[1]]}""" to "$.1[0]", """{"1":{"2":{"x":1}}}""" to "$.1.2.x", """{"1":{"${'$'}what":1}}""" to "$.1",
            """{"1":{"${'$'}hex":"0g"}}""" to "$.1", """{"1":{"${'$'}hex":"012"}}""" to "$.1", """{"1":{"${'$'}base64":"*"}}""" to "$.1",
            """{"1":{"${'$'}hex":"01","2":1}}""" to "$.1", """{"1":{"${'$'}fixed32":4294967296}}""" to "$.1", """{"1":{"${'$'}fixed64":"x"}}""" to "$.1",
            """{"1":"\ud800"}""" to "$.1",
            """{"1":{"${'$'}group":1}}""" to "$.1", """{"1":18446744073709551616}""" to "$.1",
        )
        for ((json, path) in cases) {
            val e = assertThrows(json, IllegalArgumentException::class.java) { ProtoJson.decode(JSONObject(json)) }
            assertTrue("$json: ${e.message}", e.message!!.startsWith("$path: "))
        }
    }
}
