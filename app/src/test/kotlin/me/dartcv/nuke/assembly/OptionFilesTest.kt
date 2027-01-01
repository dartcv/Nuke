package me.dartcv.nuke.assembly

import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.runtime.OptionValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class OptionFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val files by lazy { OptionFiles(tmp.root) { 7 } }

    private fun take(name: String, key: String = "font") = files.take("a.b", key, tmp.newFile().apply { writeText("x") }, name)

    @Test fun anyNameCanBeKeptAndReadAgain() {
        val names = mapOf(
            "a b.ttf" to "a b.ttf", "../x/y\n" to ".._x_y_", ".." to "file", "" to "file", "字".repeat(80) + ".ttf" to "字".repeat(56) + ".ttf",
        )
        for ((name, kept) in names) {
            val place = take(name)
            assertEquals("font-7/$kept", place)
            assertEquals(File(place), OptionValues.parse(fileOption(), place))
            assertEquals("x", File(tmp.root, "a.b/$place").readText())
        }
    }

    @Test fun cleaningLeavesTheFilesOfOtherOptions() {
        val other = take("o", key = "font_bold")
        val place = take("f")
        files.clean("a.b", "font", place)
        assertTrue(File(tmp.root, "a.b/$place").isFile)
        files.clean("a.b", "font")
        assertEquals(listOf(other.substringBefore('/')), File(tmp.root, "a.b").list()!!.toList())
        files.clean("a.none", "font")
    }

    @Test fun aFileThatIsGoneCannotBeKept() {
        assertThrows(IOException::class.java) { files.take("a.b", "font", File(tmp.root, "gone"), "x") }
    }
}
