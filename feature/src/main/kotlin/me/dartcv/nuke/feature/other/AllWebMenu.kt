package me.dartcv.nuke.feature.other

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.query.defs.WebQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/** Web pages keep the button of the menu and all its entries, whatever the page or the one that opened it wants. */
@Feature(id = "other.all_web_menu", category = Category.OTHER, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.OTHER])
@Requires(queries = [WebQueries.Create::class, WebQueries.ShowMenuButton::class, WebQueries.ShowMenuButtonOf::class, WebQueries.ChangeMenu::class])
object AllWebMenu : FeatureEntry {
    /** What a page asks for, by number: to hide some entries, or all but the basic ones. */
    private val hides = setOf(3001, 3003)

    override fun FeatureScope.install() {
        before(WebQueries.Create) {
            val intent = (receiver as Activity).intent ?: return@before
            listOf("hide_option_menu", "KRightBtn").forEach(intent::removeExtra)
        }
        before(WebQueries.ShowMenuButton) { args[0] = true }
        before(WebQueries.ShowMenuButtonOf) { args[1] = true }
        before(WebQueries.ChangeMenu) { if (requestOf(receiver!!) in hides) returnEarly(null) }
    }

    private fun requestOf(change: Any): Int = change.javaClass.instanceFields { it == Int::class.javaPrimitiveType }.single().getInt(change)
}
