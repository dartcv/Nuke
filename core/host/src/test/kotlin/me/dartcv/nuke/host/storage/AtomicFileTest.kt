package me.dartcv.nuke.host.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.concurrent.thread

class AtomicFileTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun updateCreatesParentsAndLeavesNoTemp() {
        val f = AtomicFile(File(tmp.root, "a/b/c.json"))
        assertNull(f.read())
        f.update { "x" }
        assertEquals("x", f.read())
        assertFalse(File(tmp.root, "a/b/c.json.tmp").exists())
    }

    @Test fun concurrentUpdatesAreNotLost() {
        val path = File(tmp.root, "n.txt")
        val threads = (1..4).map {
            thread { val f = AtomicFile(path); repeat(25) { f.update { (it?.toInt() ?: 0).plus(1).toString() } } }
        }
        threads.forEach { it.join() }
        assertEquals("100", AtomicFile(path).read())
    }
}
