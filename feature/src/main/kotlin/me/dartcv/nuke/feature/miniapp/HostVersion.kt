package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject

/**
 * Tells mini programs another version of WeChat. Only the text that their own code reads: WeChat's server and its JavaScript library,
 * which goes by a number of its own, still know the real one.
 */
@Feature(id = "miniapp.host_version", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.StartConfig::class, MiniAppQueries.SystemInfo::class])
object HostVersion : FeatureEntry {
    val version = stringOption(default = "8.0.99", maxLength = 16)

    private val form = Regex("""\d{1,3}(\.\d{1,3}){2,3}""")

    override fun FeatureScope.install() {
        after(MiniAppQueries.StartConfig) { told()?.let { (args[0] as JSONObject).put("version", it) } }
        mapResult<Map<String, Any?>>(MiniAppQueries.SystemInfo) { info -> told()?.let { info + ("version" to it) } ?: info }
    }

    /** Null, which leaves WeChat's own, for a text that mini programs could not compare. */
    private fun FeatureScope.told(): String? = config[version].trim().takeIf(form::matches)
}
