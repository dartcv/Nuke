package me.dartcv.nuke.feature.look

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import java.io.File
import java.io.IOException

/** The user's picture over the whole area, cut where its shape is another one. */
internal class Picture(private val bitmap: Bitmap, opacity: Int = 255) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = opacity }
    private val matrix = Matrix()

    override fun draw(canvas: Canvas) {
        val area = bounds
        val place = cover(bitmap.width, bitmap.height, area.width(), area.height())
        matrix.setScale(place.scale, place.scale)
        matrix.postTranslate(area.left + place.x, area.top + place.y)
        val saved = canvas.save()
        canvas.clipRect(area)
        canvas.drawBitmap(bitmap, matrix, paint)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = paint.alpha

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
        invalidateSelf()
    }

    @Deprecated("Drawable wants it")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    internal data class Place(val scale: Float, val x: Float, val y: Float)

    internal companion object {
        /** Takes its time: not on the main thread. */
        fun read(file: File): Bitmap = BitmapFactory.decodeFile(file.path) ?: throw IOException("Not a picture that Android can read")

        fun cover(width: Int, height: Int, toWidth: Int, toHeight: Int): Place {
            val scale = maxOf(toWidth.toFloat() / width, toHeight.toFloat() / height)
            return Place(scale, (toWidth - width * scale) / 2, (toHeight - height * scale) / 2)
        }
    }
}
