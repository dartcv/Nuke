package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.intercept
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome
import java.util.concurrent.ConcurrentHashMap

/** The switches by which WeChat tries things out with some of its users: shows them and gives those that the user chose another value. */
@Feature(
    id = "other.flags",
    category = Category.OTHER,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP, ProcessKind.OTHER],
)
@Requires(queries = [SystemQueries.FlagValue::class])
object Flags : FeatureEntry {
    val show = actionOption()

    /** Each is `name=value`. */
    val values = stringListOption(maxItems = 200)

    override fun FeatureScope.install() {
        // What WeChat asked for in this process, with the values of its own.
        val asked = ConcurrentHashMap<String, String>()
        var chosen = parse(config[values])
        config.onChange { chosen = parse(config[values]) }
        intercept(SystemQueries.FlagValue) {
            val name = args[0] as? String
            val answer = proceed()
            if (name == null || answer !is Outcome.Returned) return@intercept answer
            asked[name] = answer.value as? String ?: ""
            chosen[name]?.let(Outcome::Returned) ?: answer
        }
        onTap(show) {
            val rows = asked.toSortedMap().map { (name, value) -> DetailRow(name, value) }
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_other_flags_title),
                    sections = listOf(DetailSection("", rows)),
                    note = Strings.get(R.string.feature_other_flags_note),
                    buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
                )
            }
        }
    }

    /** Lines without a name or a value are left out. */
    internal fun parse(lines: List<String>): Map<String, String> = lines.mapNotNull { line ->
        val (name, value) = line.split('=', limit = 2).map(String::trim).takeIf { it.size == 2 } ?: return@mapNotNull null
        if (name.isEmpty()) null else name to value
    }.toMap()
}
