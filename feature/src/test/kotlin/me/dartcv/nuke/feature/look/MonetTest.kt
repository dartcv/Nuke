package me.dartcv.nuke.feature.look

import android.content.res.Resources
import android.util.TypedValue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class MonetTest {
    /** Blue ones and brownish greys, from white to black. */
    private val tint = Tint(
        accent = listOf(0xffffff, 0xd3e4ff, 0x9fcaff, 0x4d8ed6, 0x00497d, 0x000000).map { it or (0xff shl 24) },
        neutral = listOf(0xffffff, 0xf5ece6, 0x9a8f88, 0x352f2b, 0x000000).map { it or (0xff shl 24) },
    )

    private fun of(color: Long, greys: Boolean = true) = tint.of(color.toInt(), greys)

    @Test fun greensAndGreysAreTintedAsLightAsTheyWere() {
        for (color in listOf(0xff07c160, 0xff95ec69, 0xff06ad56, 0xffededed, 0xff191919)) {
            val new = of(color)!!
            assertTrue(color.toString(16), abs(Tint.lightness(new) - Tint.lightness(color.toInt())) < 6)
        }
        val accent = of(0xff07c160)!!
        assertTrue("blue now", (accent and 0xff) > (accent shr 8 and 0xff))
        assertEquals("as see-through as before", 0xe6000000.toInt(), of(0xe6000000))
        assertEquals(-1, of(0xffffffff))
    }

    @Test fun colorsWithAMeaningStay() {
        assertEquals(listOf(null, null, null), listOf(0xfffa5151, 0xff576b95, 0xffffc300).map(::of))
        assertEquals("without greys", null, of(0xffededed, greys = false))
    }

    /** An app with [colors] by their numbers; null is a list of colours. Its type 1 is another one, and 2 is not used. */
    @Suppress("DEPRECATION")
    private class App(private val colors: Map<Int, Long?>) : Resources(null, null, null) {
        private fun entry(id: Int) = (id and 0xffff).takeIf { id ushr 16 == 0x7f03 && it in colors } ?: throw NotFoundException()
        override fun getResourceTypeName(id: Int) = if (id == 0x7f010000) "anim" else "color".also { entry(id) }
        override fun getResourcePackageName(id: Int) = "com.example"
        override fun getResourceEntryName(id: Int) = "c${entry(id)}"
        override fun getValue(id: Int, value: TypedValue, resolveRefs: Boolean) {
            val color = colors[entry(id)]
            value.type = if (color == null) TypedValue.TYPE_STRING else TypedValue.TYPE_INT_COLOR_ARGB8
            value.data = color?.toInt() ?: 0
        }
    }

    @Test fun theChangedColorsOfAnAppAreFound() {
        // As in WeChat, the first number is free and there are gaps.
        val day = App(mapOf(1 to 0xff07c160, 8 to 0xfffa5151, 9 to null, 50 to 0xfffa5151))
        val night = App(mapOf(1 to 0xff07c160, 8 to 0xfffa5151, 9 to null, 50 to 0xff06ad56))
        val red = 0xfffa5151.toInt()
        val expected = mapOf(1 to ColorEntry("c1", of(0xff07c160)!!, of(0xff07c160)!!), 50 to ColorEntry("c50", red, of(0xff06ad56)!!))
        assertArrayEquals(ColorTable("com.example", 0x7f, 3, expected).encode(), Monet.read(day, night, tint, greys = true).encode())
    }

    @Test fun theTableHoldsBothValuesOfEachColor() {
        val bytes = ColorTable("com.example", 0x7f, 6, mapOf(2 to ColorEntry("b", 11, 12), 0 to ColorEntry("a", 21, 22))).encode()
        val table = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(bytes.size, table.getInt(4))
        val chunks = buildList {
            // After the header of the table and the empty list of strings, inside the package.
            var at = 12 + 28 + 288
            while (at < bytes.size) {
                add(at)
                at += table.getInt(at + 4)
            }
            assertEquals(bytes.size, at)
        }
        val (day, night) = chunks.filter { table.getShort(it).toInt() == 0x0201 }
        fun values(chunk: Int): List<Int?> {
            val start = chunk + table.getInt(chunk + 16)
            return List(table.getInt(chunk + 12)) { entry ->
                table.getInt(chunk + 84 + 4 * entry).takeIf { it != -1 }?.let { table.getInt(start + it + 12) }
            }
        }
        assertEquals(listOf(21, null, 11), values(day))
        assertEquals(listOf(22, null, 12), values(night))
        assertArrayEquals(byteArrayOf(0, 0x20), byteArrayOf(bytes[day + 20 + 29], bytes[night + 20 + 29]))
    }
}
