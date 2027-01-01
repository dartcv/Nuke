package me.dartcv.nuke.feature.look

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.WindowManager.LayoutParams
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.query.defs.LookQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.ref.WeakReference

/** A picture of the user on the page that WeChat shows while it starts. The page has no content but its background. */
@Feature(id = "look.splash", category = Category.LOOK)
@Requires(queries = [LookQueries.StartPage::class])
object Splash : FeatureEntry {
    val picture = fileOption(side = 2400)

    override fun FeatureScope.install() {
        val file = config[picture] ?: return
        // Main thread. Whichever of the two comes last puts the picture on the page.
        var ready: Picture? = null
        var page: WeakReference<Activity>? = null
        after(LookQueries.StartPage) {
            val started = receiver as Activity
            page = WeakReference(started)
            ready?.let { show(it, started) }
        }
        background {
            val read = Picture(Picture.read(file))
            post {
                ready = read
                page?.get()?.takeIf { !it.isDestroyed }?.let { show(read, it) }
            }
            // WeChat starts once; the picture need not stay in memory.
            post(delayMs = 30_000) { ready = null }
        }
    }

    @Suppress("DEPRECATION") // What came instead does not exist on Android 8.
    private fun show(picture: Picture, on: Activity) {
        val window = on.window
        window.setBackgroundDrawable(picture)
        window.addFlags(LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}
