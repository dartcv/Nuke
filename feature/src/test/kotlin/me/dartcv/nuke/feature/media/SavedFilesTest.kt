package me.dartcv.nuke.feature.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SavedFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun keepsFilesOfTheSameName() {
        val saved = SavedFiles(folder.root)
        assertEquals(emptyList<String>(), saved.all().map { it.name })
        val names = listOf("a.mp3", "a.mp3", "../b/c.mp3", "..", "x".repeat(300) + ".ogg").map { name -> saved.add(name) { it.write(1) }.name }
        assertEquals(listOf("a.mp3", "a (2).mp3", "_b_c.mp3", "file", "x".repeat(60) + ".ogg"), names)
        assertEquals(names.toSet(), saved.all().map { it.name }.toSet())
    }

    @Test fun leavesNothingOfWhatFails() {
        val saved = SavedFiles(folder.root)
        assertThrows(IOException::class.java) {
            saved.add("a.mp3") {
                it.write(1)
                throw IOException("no space")
            }
        }
        assertEquals(0, folder.root.walk().count { it.isFile })
    }
}
