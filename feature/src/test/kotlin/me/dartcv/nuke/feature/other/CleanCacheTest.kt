package me.dartcv.nuke.feature.other

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class CleanCacheTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file(path: String, bytes: Int, changed: Long): File = File(folder.root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(bytes))
        setLastModified(changed)
    }

    @Test fun onlyOldFilesOfTheFolderGo() {
        val old = file("cache/a/old", 30, 1_000)
        val new = file("cache/a/new", 40, 9_000)
        val other = file("chats/kept", 50, 1_000)
        Files.createSymbolicLink(File(folder.root, "cache/link").toPath(), other.parentFile!!.toPath())
        assertEquals(30, CleanCache.deleteOld(File(folder.root, "cache"), before = 5_000))
        assertEquals(listOf(false, true, true, true), listOf(old, old.parentFile!!, new, other).map(File::exists))
        assertEquals("a folder that is not there", 0, CleanCache.deleteOld(File(folder.root, "none"), before = 5_000))
    }
}
