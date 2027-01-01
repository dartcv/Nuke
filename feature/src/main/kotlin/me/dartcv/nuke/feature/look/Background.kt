package me.dartcv.nuke.feature.look

import android.app.Activity
import android.graphics.Bitmap
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import java.io.File
import java.util.Collections
import java.util.WeakHashMap

/**
 * A picture of the user that shines through WeChat's pages. It lies thinly over them and not below: each of WeChat's Views paints
 * a background of its own.
 */
@Feature(id = "look.background", category = Category.LOOK, hotToggle = true)
object Background : FeatureEntry {
    val picture = fileOption(side = 2400)

    /** In percent. More would make texts hard to read. */
    val strength = intOption(default = 12, range = 2..40)

    /** Pages for pictures, videos and the camera, by what WeChat calls them. */
    private val PLAIN = listOf("Gallery", "Video", "Preview", "SnsBrowse", "ImgDetail", "HdHeadImg", "ImageCrop", "RecordUI", ".scanner.", ".voip.", ".recordvideo.", ".finder.")

    override fun FeatureScope.install() {
        val covered = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        // Main thread, like all below.
        var file: File? = null
        var bitmap: Bitmap? = null

        fun cover(activity: Activity) {
            val shown = bitmap
            val page = activity.window.decorView
            if (shown == null || !isCovered(activity.javaClass.name)) return
            if (page.foreground !is Picture) page.foreground = Picture(shown, opacity(config[strength]))
            covered += page
        }

        fun uncover() {
            for (page in covered) page.foreground = null
            covered.clear()
        }

        fun refresh() {
            uncover()
            ui.activity?.let(::cover)
        }

        fun load() {
            val chosen = config[picture]
            if (chosen == file) return refresh()
            file = chosen
            bitmap = null
            if (chosen == null) return refresh()
            background {
                val read = Picture.read(chosen)
                post {
                    if (file != chosen) return@post
                    bitmap = read
                    refresh()
                }
            }
        }

        ui.onActivity { activity, front -> if (front) cover(activity) }
        config.onChange(::load)
        onCloseUi(::uncover)
        post { load() }
    }

    internal fun isCovered(page: String): Boolean = page.startsWith("com.tencent.mm.") && PLAIN.none { it in page }

    internal fun opacity(percent: Int): Int = 255 * percent / 100
}
