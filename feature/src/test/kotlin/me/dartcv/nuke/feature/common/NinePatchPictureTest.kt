package me.dartcv.nuke.feature.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NinePatchPictureTest {
    /** An edge in which [marks] says where the pixels are black. */
    private fun edge(marks: String) = marks.map { if (it == '#') 0xFF000000.toInt() else 0 }.toIntArray()

    @Test fun readsTheMarksAlongTheEdges() {
        val marks = NinePatchMarks.read(edge("...##..."), edge("..#..."), edge(".######."), edge("......"))!!
        assertEquals(listOf(2..3, 1..1, 0..5, 1..1), listOf(marks.stretchX, marks.stretchY, marks.padX, marks.padY))
    }

    @Test fun thereAreAlwaysNineParts() {
        val all = NinePatchMarks.read(edge(".######."), edge(".####."), edge("........"), edge("......"))!!
        assertEquals(1..4 to 1..2, all.stretchX to all.stretchY)
    }

    @Test fun anOrdinaryPictureHasNoMarks() {
        val colored = IntArray(8) { 0xFF00FF00.toInt() }
        assertNull(NinePatchMarks.read(colored, edge("..#..."), edge("........"), edge("......")))
        assertNull(NinePatchMarks.read(edge("........"), edge("..#..."), edge("........"), edge("......")))
    }

    @Test fun writesTheChunkOfAndroidsTools() {
        val chunk = ByteBuffer.wrap(NinePatchMarks(2..3, 1..1, 1..4, 0..3).chunk(width = 6, height = 4)).order(ByteOrder.nativeOrder())
        assertEquals(84, chunk.capacity())
        assertEquals(listOf<Byte>(1, 2, 2, 9), List(4) { chunk.get() })
        assertEquals(listOf(0, 0, 1, 1, 0, 0, 0, 2, 4, 1, 2), List(11) { chunk.getInt() })
        assertEquals(List(9) { 1 }, List(9) { chunk.getInt() })
    }
}
