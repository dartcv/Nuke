package me.dartcv.nuke.feature.common

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A picture of the user's that grows with what it surrounds: where its marks say so, or in the middle when it has none. */
internal class NinePatchPicture private constructor(private val bitmap: Bitmap, private val marks: NinePatchMarks) {
    fun drawable(resources: Resources): Drawable {
        val padding = Rect(marks.padX.first, marks.padY.first, bitmap.width - 1 - marks.padX.last, bitmap.height - 1 - marks.padY.last)
        return NinePatchDrawable(resources, bitmap, marks.chunk(bitmap.width, bitmap.height), padding, null)
    }

    companion object {
        /** So that a picture of 120 pixels is 40 dp wide, as WeChat's own are. */
        private const val DENSITY = 480

        /** Null when [file] is not a picture, or has no middle to stretch. */
        fun read(file: File): NinePatchPicture? {
            val whole = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inScaled = false }) ?: return null
            val width = whole.width
            val height = whole.height
            if (width < 5 || height < 5) return null
            fun row(y: Int) = IntArray(width).also { whole.getPixels(it, 0, width, 0, y, width, 1) }
            fun column(x: Int) = IntArray(height).also { whole.getPixels(it, 0, 1, x, 0, 1, height) }
            val marks = NinePatchMarks.read(row(0), column(0), row(height - 1), column(width - 1))
            val picture = if (marks == null) whole else Bitmap.createBitmap(whole, 1, 1, width - 2, height - 2)
            picture.density = DENSITY
            return NinePatchPicture(picture, marks ?: NinePatchMarks.middle(width, height))
        }
    }
}

/** What of a picture is stretched and what is left for the content, in both directions and in pixels of the picture without its edge. */
internal class NinePatchMarks(val stretchX: IntRange, val stretchY: IntRange, val padX: IntRange, val padY: IntRange) {
    /** What Android's own tools would have written into the picture, in the order of the C structure `Res_png_9patch`. */
    fun chunk(width: Int, height: Int): ByteArray = ByteBuffer.allocate(32 + 4 * 4 + 9 * 4).order(ByteOrder.nativeOrder()).apply {
        // Read before, two ends in each direction, and nine parts.
        put(byteArrayOf(1, 2, 2, 9))
        repeat(2) { putInt(0) }
        for (side in listOf(padX.first, width - 1 - padX.last, padY.first, height - 1 - padY.last)) putInt(side)
        putInt(0)
        for (range in listOf(stretchX, stretchY)) putInt(range.first).putInt(range.last + 1)
        // No part is of one color.
        repeat(9) { putInt(1) }
    }.array()

    companion object {
        /** From the pixels along the four edges, black where something is marked; null when they are not such marks. */
        fun read(top: IntArray, left: IntArray, bottom: IntArray, right: IntArray): NinePatchMarks? {
            val stretchX = marked(top)?.within(top.size) ?: return null
            val stretchY = marked(left)?.within(left.size) ?: return null
            return NinePatchMarks(stretchX, stretchY, marked(bottom) ?: stretchX, marked(right) ?: stretchY)
        }

        fun middle(width: Int, height: Int) = NinePatchMarks(
            stretchX = width / 2..width / 2,
            stretchY = height / 2..height / 2,
            padX = width / 4..width * 3 / 4,
            padY = height / 4..height * 3 / 4,
        )

        /** The first run of black pixels. Null without one, and when there is any other color: then the edge belongs to the picture. */
        private fun marked(edge: IntArray): IntRange? {
            val inner = edge.copyOfRange(1, edge.size - 1)
            if (inner.any { it != BLACK && it ushr 24 != 0 }) return null
            val first = inner.indexOf(BLACK)
            if (first < 0) return null
            val end = (first until inner.size).firstOrNull { inner[it] != BLACK } ?: inner.size
            return first until end
        }

        /** Leaves a pixel at both ends, so that there are always nine parts. */
        private fun IntRange.within(edge: Int): IntRange = maxOf(first, 1)..minOf(last, edge - 4)

        private const val BLACK = 0xFF000000.toInt()
    }
}
