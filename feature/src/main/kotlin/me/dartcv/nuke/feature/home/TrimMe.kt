package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.query.defs.TabPageQueries
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Leaves rows out of the Me page. */
@Feature(id = "home.trim_me", category = Category.HOME, hotToggle = true)
@Requires(queries = [TabPageQueries.HideRow::class])
object TrimMe : FeatureEntry {
    /** With the keys by which WeChat knows them. The server decides which of two looks a row has. */
    enum class Row(vararg val keys: String) {
        SERVICES("settings_mm_wallet"),
        FAVORITES("settings_mm_favorite"),
        MOMENTS("settings_my_album"),
        WORKS("settings_my_finder_album", "settings_my_finder_and_biz"),
        CARDS(OLD_CARDS, NEW_CARDS),
        STICKERS("settings_emoji_store"),
    }

    val rows = enumSetOption<Row>()
    val oldCards = boolOption(default = false)

    override fun FeatureScope.install() {
        // What WeChat itself wants, by the page and the key. Main thread.
        val wanted = WeakHashMap<Any, HashMap<String, Boolean>>()
        val keys = Row.entries.flatMapTo(HashSet()) { it.keys.asList() }
        before(TabPageQueries.HideRow) {
            val key = args[0] as String
            if (key !in keys) return@before
            wanted.getOrPut(receiver ?: return@before, ::HashMap)[key] = args[1] as Boolean
            args[1] = isHidden(key, args[1] as Boolean)
        }
        fun applyAgain() {
            val hide = queries.method(TabPageQueries.HideRow)
            for ((page, rows) in wanted.entries.map { it.key to it.value.toMap() }) for ((key, isHidden) in rows) Members.invoke(hide, page, key, isHidden)
        }
        config.onChange(::applyAgain)
        onCloseUi(::applyAgain)
    }

    /** What becomes of a row that WeChat wants to show, or to hide as [byWeChat] says. */
    private fun FeatureScope.isHidden(key: String, byWeChat: Boolean): Boolean = when {
        config[rows].any { key in it.keys } -> true
        config[oldCards] && key == NEW_CARDS -> true
        config[oldCards] && key == OLD_CARDS -> false
        else -> byWeChat
    }

    private const val OLD_CARDS = "settings_mm_cardpackage"
    private const val NEW_CARDS = "settings_mm_cardpackage_new"
}
