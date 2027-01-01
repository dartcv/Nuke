package me.dartcv.nuke.feature.other

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.query.defs.WebQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg

/** Opens links in the browser of the phone, except those to the domains that the user keeps in WeChat. */
@Feature(id = "other.open_links_outside", category = Category.OTHER, hotToggle = true)
@Requires(queries = [WebQueries.OpenPage::class])
object OpenLinksOutside : FeatureEntry {
    /** At first those of WeChat, whose pages need its login or its payment. */
    val inside = stringOption(default = "qq.com weixin.com wechat.com weixinbridge.com tenpay.com wechatpay.cn", maxLength = 500)

    /** Whatever cannot be part of a domain, as people separate lists in many ways. */
    private val separators = Regex("[^\\p{L}\\p{N}.*-]+")

    /** The host as browsers see it: after a name and password, before the port. */
    private val hostOf = Regex("^https?://(?:[^/?#\\\\@]*@)?([^/?#\\\\:@]+)", RegexOption.IGNORE_CASE)

    override fun FeatureScope.install() {
        before(WebQueries.OpenPage) {
            // Some callers name the class with its package.
            if (args[1] != "webview" || (args[2] as? String)?.endsWith(".ui.tools.WebViewUI") != true) return@before
            val address = (args[3] as? Intent)?.getStringExtra("rawUrl") ?: return@before
            if (!goesOutside(address, config[inside])) return@before
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                arg<Context>(0).startActivity(browser)
            } catch (_: ActivityNotFoundException) {
                return@before
            }
            returnEarly(null)
        }
    }

    internal fun goesOutside(address: String, inside: String): Boolean {
        val host = hostOf.find(address)?.groupValues?.get(1)?.lowercase() ?: return false
        return inside.lowercase().split(separators).map { it.removePrefix("*").trim('.') }.none { it.isNotEmpty() && (host == it || host.endsWith(".$it")) }
    }
}
