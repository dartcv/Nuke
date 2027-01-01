package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.query.defs.WebQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Opens pages against which WeChat would warn, or which it asks to open elsewhere: its server then answers with the address of a page
 * that says so, and the one asked for takes its place. What the web view itself finds wrong, such as a bad certificate, stays.
 */
@Feature(id = "other.no_web_warnings", category = Category.OTHER, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.OTHER])
@Requires(queries = [WebQueries.PageAnswer::class])
object NoWebWarnings : FeatureEntry {
    private val warning = Regex("https?://weixin110\\.qq\\.com/cgi-bin/mmspamsupport-bin/.*")

    override fun FeatureScope.install() {
        before(WebQueries.PageAnswer) {
            val asked = (0 until args.size).firstNotNullOfOrNull { args[it] as? String } ?: return@before
            if (isWarning(asked)) return@before
            val answer = args[args.size - 2] ?: return@before
            answer.javaClass.instanceFields { it == String::class.java }.forEach { if (isWarning(it.get(answer) as String?)) it.set(answer, asked) }
        }
    }

    internal fun isWarning(address: String?): Boolean = address != null && warning.matches(address)
}
