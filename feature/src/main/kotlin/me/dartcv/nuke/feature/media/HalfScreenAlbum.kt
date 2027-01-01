package me.dartcv.nuke.feature.media

import android.annotation.TargetApi
import android.app.Activity
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The page on which a chat lets the user choose media covers only its lower part, and a tap above it closes the page. */
@TargetApi(Build.VERSION_CODES.R)
@Feature(id = "media.half_screen_album", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.OpenPicker::class])
object HalfScreenAlbum : FeatureEntry {
    val height = intOption(default = 70, range = 40..90)

    private const val DIM = 0.4f

    override fun FeatureScope.install() {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) { "Before Android 11 a page cannot let the one below it shine through" }
        // Before WeChat makes the page, so that the chat below stays drawn.
        before(MediaQueries.OpenPicker) {
            val page = receiver as Activity
            if (isForChat(page.intent)) page.setTranslucent(true)
        }
        after(MediaQueries.OpenPicker) {
            val page = receiver as Activity
            if (!isForChat(page.intent) || page.isFinishing) return@after
            page.setFinishOnTouchOutside(true)
            page.window.run {
                setGravity(Gravity.BOTTOM)
                setLayout(MATCH_PARENT, page.resources.displayMetrics.heightPixels * config[height] / 100)
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(DIM)
            }
        }
    }
}
