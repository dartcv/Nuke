package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.home.QuickButton.Entry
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
