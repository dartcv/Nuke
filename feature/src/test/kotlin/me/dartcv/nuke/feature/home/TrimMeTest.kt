package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.TrimMe.Row
import me.dartcv.nuke.query.defs.TabPageQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class TrimMeTest {
    class Page {
        val hidden = HashSet<String>()
        fun hide(key: String, hides: Boolean) {
            if (hides) hidden += key else hidden -= key
        }
    }

    private val hide = Page::class.java.declaredMethods.single { it.name == "hide" }
    private val scope = FakeScope(mapOf(TabPageQueries.HideRow to hide))
    private val page = Page()

    private fun show(vararg keys: String) = keys.forEach { scope.call(hide, it, false, receiver = page) { args -> page.hide(it, args[1] as Boolean) } }

    @Test fun whatTheUserDoesNotWantStaysHidden() {
        scope.values[TrimMe.rows] = setOf(Row.MOMENTS, Row.WORKS)
        scope.install(TrimMe)
        show("settings_my_album", "settings_my_finder_and_biz", "settings_mm_wallet", "more_setting")
        assertEquals(setOf("settings_my_album", "settings_my_finder_and_biz"), page.hidden)
    }

    @Test fun theOldCardsStandForTheNew() {
        scope.values[TrimMe.oldCards] = true
        scope.install(TrimMe)
        scope.call(hide, "settings_mm_cardpackage", true, receiver = page) { args -> page.hide("settings_mm_cardpackage", args[1] as Boolean) }
        show("settings_mm_cardpackage_new")
        assertEquals(setOf("settings_mm_cardpackage_new"), page.hidden)
    }
}
