package me.dartcv.nuke.capability.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictJsonTest {
    private fun problem(text: String) = assertThrows(DecodeException::class.java) { StrictJson.parseObject(text) }.message!!

    @Test fun readsEveryKindOfValue() {
        val o = StrictJson.parseObject(""" {"a":[1,-0,9223372036854775807,1.5e2,"x"],"b":{"c":true,"d":false,"e":null},"":{}, "f":[]} """)
        val a = o.getJSONArray("a")
        assertEquals(listOf(1L, 0L, Long.MAX_VALUE, 150.0, "x"), List(a.length()) { a.get(it) })
        val b = o.getJSONObject("b")
        assertEquals(listOf(true, false, true), listOf(b.get("c"), b.get("d"), b.isNull("e") && b.has("e")))
        assertEquals(0, o.getJSONObject("").length() + o.getJSONArray("f").length())
    }

    @Test fun readsEscapes() {
        assertEquals("\"\\/\b\u000c\n\r\t\u00e9\ud83d\ude00", StrictJson.parseObject("""{"a":"\"\\\/\b\f\n\r\t\u00E9\ud83d\ude00"}""").getString("a"))
    }

    @Test fun rejectsRepeatedKeys() {
        assertEquals("$: repeated key at offset 7", problem("""{"a":1,"a":2}"""))
        assertTrue(problem("""{"a":1,"\u0061":2}""").contains("repeated key"))
    }

    @Test fun rejectsWhatIsNotJson() {
        val wrong = listOf(
            "", " ", "[]", "1", "{", "{}x", "{} {}", "{'a':1}", "{a:1}", """{"a":1,}""", """{"a":[1,]}""", """{"a":[,1]}""", """{"a"}""", """{"a":}""",
            """{"a":01}""", """{"a":+1}""", """{"a":.5}""", """{"a":1.}""", """{"a":1e}""", """{"a":-}""", """{"a":NaN}""", """{"a":tru}""", """{"a":nullx}""",
            """{"a":"x}""", """{"a":"\x"}""", """{"a":"\u12g4"}""", """{"a":"\u+123"}""", "{\"a\":\"\n\"}", "{\"a\":1}\u0000", "{/**/}", "\ufeff{}", """{"a":1e999}""",
        )
        for (text in wrong) problem(text)
    }

    @Test fun limitsDepthSizeAndCount() {
        fun nested(depth: Int) = "{\"a\":" + "[".repeat(depth - 1) + "]".repeat(depth - 1) + "}"
        StrictJson.parseObject(nested(32))
        assertTrue(problem(nested(33)).contains("32 levels"))
        assertTrue(problem("{\"a\":" + "[".repeat(60_000)).contains("32 levels"))

        fun wide(values: Int) = "{\"a\":[" + List(values - 2) { "1" }.joinToString(",") + "]}"
        StrictJson.parseObject(wide(16_384))
        assertTrue(problem(wide(16_385)).contains("16384 values"))

        fun long(bytes: Int) = "{\"a\":\"" + "\u00e9".repeat((bytes - 8) / 2) + "\"}"
        StrictJson.parseObject(long(8_388_608))
        assertTrue("bytes count, not characters", problem(long(8_388_610)).contains("8388608 bytes"))
    }

    @Test fun integersBeyondEveryNumberAreRejected() {
        // Android's JSONObject refuses them with its own exception.
        assertTrue(problem("{\"a\":1${"0".repeat(400)}}").contains("too large at offset 5"))
    }

    @Test fun integersThatDoNotFitStayExact() {
        assertEquals("9223372036854775808", StrictJson.parseObject("""{"a":9223372036854775808}""").get("a").toString())
    }
}
