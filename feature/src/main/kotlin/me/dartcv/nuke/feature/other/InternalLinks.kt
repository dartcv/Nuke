package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Opens one of WeChat's pages by the link that WeChat itself has for it in chats and articles. */
@Feature(id = "other.internal_links", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.OpenLink::class])
object InternalLinks : FeatureEntry {
    val open = actionOption()

    private const val START = "weixin://"

    override fun FeatureScope.install() {
        val jump = queries.method(SystemQueries.OpenLink)
        // It keeps nothing: WeChat makes one of its own, too.
        val handler = jump.declaringClass.getDeclaredConstructor().newInstance()
        onTap(open) {
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_other_internal_links_title),
                    input = TextInput(hint = Strings.get(R.string.feature_other_internal_links_hint), text = START, maxLength = 2000),
                    buttons = listOf(
                        DialogButton(Strings.get(R.string.web_close)),
                        DialogButton(Strings.get(R.string.option_other_internal_links_open_title), isMain = true) {
                            val opened = Members.invoke(jump, handler, ui.activity, typed.trim(), true, null, null) as Boolean
                            if (!opened) ui.toast(R.string.feature_other_internal_links_unknown)
                        },
                    ),
                )
            }
        }
    }
}
