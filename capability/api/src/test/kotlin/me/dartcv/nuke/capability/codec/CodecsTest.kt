package me.dartcv.nuke.capability.codec

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecsTest {
    private enum class Color { RED, BLUE }

    private fun problem(codec: Codec<*>, json: Any?) = assertThrows(DecodeException::class.java) { codec.decode(json, "$.x") }.message

    @Test fun integersTakeOnlyWholeNumbersInRange() {
        assertEquals(5, Codecs.INT.decode(5L, "$"))
        assertEquals(5L, Codecs.LONG.decode(5, "$"))
        assertEquals("$.x: expected a 32-bit integer", problem(Codecs.INT, 2147483648L))
        for (wrong in listOf(1.0, 1.5, "1", true, null, JSONObject.NULL, Long.MAX_VALUE.toBigInteger() + 1.toBigInteger())) {
            assertEquals("$.x: expected a 64-bit integer", problem(Codecs.LONG, wrong))
        }
    }

    @Test fun nothingIsConverted() {
        assertEquals("$.x: expected a boolean", problem(Codecs.BOOLEAN, "true"))
        assertEquals("$.x: expected a string", problem(Codecs.STRING, 1))
        assertEquals("$.x: expected a number", problem(Codecs.DOUBLE, "1"))
        assertEquals(1.0, Codecs.DOUBLE.decode(1L, "$"), 0.0)
        assertEquals("$.x: expected a string", problem(Codecs.STRING, JSONObject.NULL))
    }

    @Test fun onlyFiniteNumbersAreWritten() {
        assertThrows(IllegalArgumentException::class.java) { Codecs.DOUBLE.encode(Double.NaN) }
        assertEquals(1.5, Codecs.DOUBLE.encode(1.5))
    }

    @Test fun constructorChecksAreProblems() {
        val e = assertThrows(DecodeException::class.java) { ObjectReader.build("$.x") { require(false) { "needs a or b" } } }
        assertEquals("$.x: needs a or b", e.message)
    }

    @Test fun bytesAreBase64() {
        val bytes = byteArrayOf(0, -1, 62)
        assertEquals("AP8+", Codecs.BYTES.encode(bytes))
        assertArrayEquals(bytes, Codecs.BYTES.decode("AP8+", "$"))
        val any = JSONObject("{\"a\":[1,null]}")
        assertTrue(any.similar(Codecs.OBJECT.decode(Codecs.OBJECT.encode(any), "$")))
        assertEquals("$.x: expected an object", problem(Codecs.OBJECT, "a"))
        assertEquals("$.x: expected base64", problem(Codecs.BYTES, "A?"))
    }

    @Test fun enumsAreTheirNames() {
        val codec = Codecs.enum(Color.entries)
        assertEquals("BLUE", codec.encode(Color.BLUE))
        assertEquals(Color.RED, codec.decode("RED", "$"))
        assertEquals("$.x: expected one of RED, BLUE", problem(codec, "red"))
    }

    @Test fun collectionsNameTheElement() {
        val list = Codecs.list(Codecs.INT)
        assertEquals(listOf(1, 2), list.decode(list.encode(listOf(1, 2)), "$"))
        assertEquals("$.x[1]: expected a 32-bit integer", problem(list, JSONArray("[1,\"2\"]")))
        assertEquals("$.x[0]: expected a 32-bit integer", problem(list, JSONArray("[null]")))
        assertEquals("$.x: expected an array", problem(list, JSONObject()))
        val map = Codecs.map(Codecs.nullable(Codecs.STRING))
        val value = mapOf("a" to "b", "c" to null)
        assertEquals(value, map.decode(map.encode(value), "$"))
        assertEquals("$.x.a: expected a string", problem(map, JSONObject("{\"a\":1}")))
        assertEquals("$.x: expected an object", problem(map, JSONArray()))
        assertNull(Codecs.nullable(Codecs.INT).decode(null, "$"))
    }

    @Test fun rulesAreChecked() {
        val text = Codecs.size(Codecs.STRING, 1, 2)
        assertEquals("code points count", "\ud83d\ude00\ud83d\ude00", text.decode("\ud83d\ude00\ud83d\ude00", "$"))
        assertEquals("$.x: size must be from 1 to 2", problem(text, ""))
        assertEquals("$.x: size must be from 1 to 2", problem(text, "abc"))
        assertEquals("$.x: size must be from 1 to 2", problem(Codecs.size(Codecs.list(Codecs.INT), 1, 2), JSONArray()))
        assertEquals("$.x: must be from -1 to 3", problem(Codecs.range(Codecs.INT, -1, 3), 4))
        assertEquals("$.x: must match ^[a-z]+$", problem(Codecs.pattern(Codecs.STRING, "^[a-z]+$"), "a1"))
    }

    @Test fun objectsAreClosed() {
        val reader = ObjectReader(JSONObject("{\"a\":1,\"n\":null}"), "$.x", setOf("a", "b", "n"))
        assertEquals(1, reader.required("a", Codecs.INT))
        assertEquals("$.x.b: is required", assertThrows(DecodeException::class.java) { reader.required("b", Codecs.INT) }.message)
        assertFalse(reader.has("b"))
        assertNull(reader.required("n", Codecs.nullable(Codecs.INT)))
        assertEquals("$.x: unknown field \"c\"", assertThrows(DecodeException::class.java) { ObjectReader(JSONObject("{\"c\":1}"), "$.x", setOf("a")) }.message)
        assertEquals("$.x: expected an object", assertThrows(DecodeException::class.java) { ObjectReader("a", "$.x", setOf()) }.message)
        assertEquals("$.x: expected an object", assertThrows(DecodeException::class.java) { ObjectReader.tag(null, "$.x") }.message)
        assertEquals("$.x.type: expected a string", assertThrows(DecodeException::class.java) { ObjectReader.tag(JSONObject("{\"type\":1}"), "$.x") }.message)
    }
}
