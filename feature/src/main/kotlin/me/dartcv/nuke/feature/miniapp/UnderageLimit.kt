package me.dartcv.nuke.feature.miniapp

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.WebViewQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.ProcessKind

/**
 * Moves the page that stops a minor from playing a mini game out of the way. It only changes the web view on this phone; a
 * game that asks its own server about the time of day can still refuse.
 */
@Feature(
    id = "miniapp.bypass_underage_limit",
    category = Category.MINIAPP,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP],
)
@Optional(queries = [WebViewQueries.XWebViewLoadUrl::class, WebViewQueries.PSSdkLoadUrl::class])
object UnderageLimit : FeatureEntry {
    private const val BLOCKED = "https://jiazhang.qq.com/healthy/dist/faceRecognition/game_no.html?"

    override fun FeatureScope.install() {
        val targets = listOf(WebViewQueries.XWebViewLoadUrl, WebViewQueries.PSSdkLoadUrl).filter(::isAvailable)
        for (target in targets) {
            before(target) {
                val url = args[0] as? String ?: return@before
                if (!url.startsWith(BLOCKED)) return@before
                val view = receiver as? View ?: return@before
                view.translationX = 99_999f
                view.translationY = 99_999f
                view.scaleX = 0.01f
                view.scaleY = 0.01f
            }
        }
    }
}
