package me.dartcv.nuke.feature.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files

class SavedFilesTest {
    private val root: File = Files.createTempDirectory("saved").toFile()
    private val saved = SavedFiles(root)

    private fun add(pack: String, name: String, time: Long = 0) = saved.add(pack, name) { it.write(name.toByteArray()) }.also { it.setLastModified(1_000_000 + time * 1000) }

    /** The ids of all files by pack. */
    private fun all() = saved.packs().associate { pack -> pack.id to pack.files.map { it.id } }

    @Test fun whatWasThereBeforePacksIsInTheFirstOne() {
        File(root, "saved").mkdirs()
        File(root, "saved/old.gif").writeText("x")
        assertEquals(mapOf("" to listOf("old.gif")), all())
    }

    @Test fun packsHaveFilesOfTheirOwn() {
        assertEquals("the first is there before anything is kept", mapOf("" to emptyList<String>()), all())
        add("", "a.gif", 1)
        val cats = saved.addPack("Cats")
        saved.addPack("Birds")
        add(cats, "a.gif", 1)
        add(cats, "b.gif", 2)
        assertEquals(listOf("", "Birds", "Cats"), saved.packs().map { it.id })
        assertEquals(mapOf("" to listOf("a.gif"), "Birds" to emptyList(), "Cats" to listOf("Cats/b.gif", "Cats/a.gif")), all())
        assertEquals("a.gif", saved.file("Cats/a.gif").readText())
    }

    @Test fun namesThatAreTakenGetANumber() {
        assertEquals(listOf("Cats", "Cats (2)"), List(2) { saved.addPack("Cats") })
        assertEquals("Cats (3)", saved.renamePack("Cats (2)", " Cats. "))
        assertEquals("Cats", saved.renamePack("Cats", "Cats"))
        add("Cats", "a.gif")
        add("", "a.gif")
        saved.move("a.gif", "Cats")
        assertEquals(setOf("Cats/a.gif", "Cats/a (2).gif"), all().getValue("Cats").toSet())
    }

    @Test fun aRenamedFileKeepsItsEnding() {
        add("", "a.mp3", 1)
        add("", "b.mp3", 2)
        saved.rename("a.mp3", "b")
        saved.rename("b.mp3", "b")
        saved.rename("b.mp3", "x/y.z")
        assertEquals(mapOf("" to listOf("x_y.z.mp3", "b (2).mp3")), all())
    }

    @Test fun aPackGoesWithItsFiles() {
        add("", "a.gif")
        saved.addPack("Cats")
        add("Cats", "b.gif")
        saved.removePack("Cats")
        assertEquals(mapOf("" to listOf("a.gif")), all())
        assertThrows(IOException::class.java) { saved.removePack("") }
        saved.remove("a.gif")
        assertEquals(mapOf("" to emptyList<String>()), all())
    }

    @Test fun nothingOutsideIsReached() {
        add("", "a.gif")
        saved.addPack("Cats")
        File(root, "secret").writeText("x")
        for (id in listOf("../secret", "Cats/../../secret", "..", "", "Cats", "/a.gif", "./a.gif", "gone.gif")) {
            assertThrows(id, FileNotFoundException::class.java) { saved.file(id) }
        }
        for (pack in listOf("..", ".", "Cats/..", "gone")) {
            assertThrows(pack, IOException::class.java) { saved.move("a.gif", pack) }
            assertThrows(pack, IOException::class.java) { saved.removePack(pack) }
            assertThrows(pack, IOException::class.java) { add(pack, "b.gif") }
        }
        assertEquals(setOf("saved", "secret"), root.list()!!.toSet())
        assertEquals("nothing else can name a place", ".._x", saved.addPack("../x").let { if (it == "_x") ".._x" else it })
    }

    @Test fun whatIsNotFinishedLeavesNothing() {
        assertThrows(IOException::class.java) { saved.add("", "a.gif") { throw IOException("gone") } }
        assertEquals(mapOf("" to emptyList<String>()), all())
        assertEquals(0, File(root, "saved").list()!!.size)
    }
}
