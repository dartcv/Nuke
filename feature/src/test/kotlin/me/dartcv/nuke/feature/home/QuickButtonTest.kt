package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.QuickButton.Entry
import me.dartcv.nuke.query.defs.PageQueries
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuickButtonTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun eachEntryIsAShortcut() {
        assertEquals(Shortcut.entries, QuickButton.chosen(Entry.entries.toSet()))
        assertEquals(listOf(Shortcut.PAY, Shortcut.CHAT), QuickButton.chosen(setOf(Entry.CHAT, Entry.PAY)))
    }

    @Test fun aTapOpensTheMenuUnlessThereIsOneEntry() {
        val scope = FakeScope(mapOf(PageQueries.PayCode to Any::class.java))
        val menus = ArrayList<List<Shortcut>>()
        fun tap(vararg entries: Entry) = with(QuickButton) {
            scope.values[QuickButton.entries] = entries.toSet()
            scope.tapped { menus += it }
        }
        tap(Entry.SETTINGS, Entry.PAY, Entry.SCAN)
        assertEquals("this WeChat has no page to scan", listOf(listOf(Shortcut.PAY, Shortcut.SETTINGS)), menus)
        assertEquals(0, scope.settingsOpened)
        tap(Entry.SETTINGS, Entry.SCAN)
        assertEquals(1, scope.settingsOpened)
        tap()
        assertEquals("where the entries are chosen", 2, scope.settingsOpened)
        assertEquals(1 to 0, menus.size to scope.dialogs.size)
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
