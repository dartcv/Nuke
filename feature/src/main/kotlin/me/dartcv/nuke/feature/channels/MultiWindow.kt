package me.dartcv.nuke.feature.channels

import android.content.Intent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.WebQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Opens every article as a window of its own among the recent apps, so that one can go back and forth between it and the chats. */
@Feature(id = "channels.multi_window", category = Category.CHANNELS, hotToggle = true)
@Requires(queries = [WebQueries.OpenPage::class])
object MultiWindow : FeatureEntry {
    private val article = Regex("https?://mp\\.weixin\\.qq\\.com/s[/?].*")

    override fun FeatureScope.install() {
        before(WebQueries.OpenPage) {
            val intent = args[3] as? Intent ?: return@before
            if (isArticle(args[2] as? String ?: return@before, intent.getStringExtra("rawUrl"))) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
        }
    }

    /** WeChat has a page of its own for most articles; others open as web pages. */
    internal fun isArticle(page: String, address: String?): Boolean =
        ".TmplWebView" in page || page.endsWith("WebViewUI") && address != null && article.matches(address)
}
