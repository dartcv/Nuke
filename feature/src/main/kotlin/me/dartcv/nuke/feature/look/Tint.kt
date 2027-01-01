package me.dartcv.nuke.feature.look

import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.roundToInt

/** The colours that Android made of the wallpaper: each list goes from white to black. */
internal class Tint(accent: List<Int>, neutral: List<Int>) {
    private val accent = accent.map { it to lightness(it) }
    private val neutral = neutral.map { it to lightness(it) }

    /**
     * What stands for one of the app's own colours: WeChat's green gets the accent, a grey the neutral colours, each as light as it
     * was, so that texts stay as easy to read. Any other says something, such as red, and stays: null.
     */
    fun of(color: Int, greys: Boolean): Int? {
        val (r, g, b) = parts(color)
        val palette = when {
            isGreen(r, g, b) -> accent
            greys && maxOf(r, g, b) - minOf(r, g, b) <= 8 -> neutral
            else -> return null
        }
        return (color and (0xff shl 24)) or (at(palette, lightness(color)) and 0xffffff)
    }

    private fun at(palette: List<Pair<Int, Double>>, lightness: Double): Int {
        val below = palette.indexOfFirst { it.second <= lightness }
        if (below == 0) return palette.first().first
        if (below < 0) return palette.last().first
        val (light, high) = palette[below - 1]
        val (dark, low) = palette[below]
        val share = (lightness - low) / (high - low)
        return parts(light).zip(parts(dark)).fold(0) { color, (a, b) -> color shl 8 or (b + (a - b) * share).roundToInt() }
    }

    private fun isGreen(r: Int, g: Int, b: Int): Boolean {
        val spread = g - minOf(r, b)
        if (g < maxOf(r, b) || g < 0x40 || spread < 0.45 * g) return false
        val hue = 120 + 60.0 * (b - r) / spread
        return hue in 90.0..165.0
    }

    companion object {
        private fun parts(color: Int) = listOf(color shr 16 and 0xff, color shr 8 and 0xff, color and 0xff)

        /** From 0 to 100, as the eye sees it: L* of CIELAB. */
        fun lightness(color: Int): Double {
            val (r, g, b) = parts(color).map { part ->
                val c = part / 255.0
                if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
            return if (y <= 216.0 / 24389) y * 24389 / 27 else 116 * cbrt(y) - 16
        }
    }
}
