package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Lets WeChat write its log to Android's too, by its own switch for that. It never goes into the module's log, as it names people
 * and may hold what they wrote.
 */
@Feature(
    id = "other.host_logs",
    category = Category.OTHER,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP, ProcessKind.OTHER],
)
@Requires(queries = [SystemQueries.LogToConsole::class])
object HostLogs : FeatureEntry {
    override fun FeatureScope.install() {
        val switch = queries.method(SystemQueries.LogToConsole)
        Members.invoke(switch, null, true)
        onClose { Members.invoke(switch, null, false) }
    }
}
