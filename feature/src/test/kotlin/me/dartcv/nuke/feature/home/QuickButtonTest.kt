package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.PageQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuickButtonTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = FakeScope(mapOf(PageQueries.PayCode to Any::class.java, PageQueries.Search to Any::class.java))

    @Test fun offersWhatThisWeChatHas() {
        assertEquals(listOf(Shortcut.PAY), scope.shortcuts(setOf(Shortcut.PAY, Shortcut.SCAN)))
        assertEquals(
            "those without a page are always there, in the order of the menu",
            listOf(Shortcut.PAY, Shortcut.SEARCH, Shortcut.CHAT, Shortcut.MARK_READ, Shortcut.SETTINGS, Shortcut.RESTART, Shortcut.STOP),
            scope.shortcuts(Shortcut.entries.toSet()),
        )
    }

    @Test fun aTapOpensTheMenuUnlessThereIsOneEntry() {
        val menus = ArrayList<List<MenuEntry>>()
        fun tap(vararg entries: Shortcut, own: List<String> = emptyList()) = with(QuickButton) {
            scope.values[QuickButton.entries] = entries.toSet()
            scope.values[QuickButton.own] = own
            scope.tapped { menus += it }
        }
        tap(Shortcut.SETTINGS, Shortcut.PAY, Shortcut.SCAN)
        assertEquals("this WeChat has no page to scan", listOf("outlined_wechatpay", "outlined_tool"), menus.single().map { it.icon })
        assertEquals(0, scope.settingsOpened)
        menus.single().last().onTap()
        assertEquals(1, scope.settingsOpened)
        tap(Shortcut.SETTINGS, Shortcut.SCAN)
        assertEquals(2, scope.settingsOpened)
        tap()
        assertEquals("where the entries are chosen", 3, scope.settingsOpened)
        tap(Shortcut.SETTINGS, own = listOf("Steps = com.tencent.mm.plugin.exdevice.ui.ExdeviceRankInfoUI", "nonsense"))
        assertEquals("what is no entry is left out", "Steps", menus.last().last().title)
        assertEquals(2 to 2, menus.size to menus.last().size)
    }

    @Test fun readsTheEntriesOfTheUser() {
        val entry = OwnEntry.of(" Steps = com.tencent.mm.plugin.exdevice.ui.Rank\$UI ")!!
        assertEquals("Steps" to "com.tencent.mm.plugin.exdevice.ui.Rank\$UI", entry.name to entry.page)
        for (wrong in listOf("", "Steps", "=com.tencent.mm.ui.LauncherUI", "Steps=", "Steps=LauncherUI", "Steps=com.tencent mm", "Steps=https://a.b/c", "Steps=com..mm")) {
            assertNull(wrong, OwnEntry.of(wrong))
        }
    }

    @Test fun remembersItsPlace() {
        val file = File(folder.root, "place")
        val place = QuickButton.Place(file)
        val start = place.read()
        place.write(0.25f, 1f)
        assertEquals(0.25f to 1f, place.read())
        for (broken in listOf("", "0.5", "a b", "2 0.5")) {
            file.writeText(broken)
            assertEquals(start, place.read())
        }
    }
}
