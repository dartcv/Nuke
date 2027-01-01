package me.dartcv.nuke.query.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostIdentityTest {
    private val a = CodeFile("/a.apk", 1, 2, 3, 4, 5)
    private val b = CodeFile("/b.apk", 1, 9, 3, 4, 5)
    private fun id(code: Long = 1, name: String = "9.2", files: List<CodeFile>? = listOf(a, b), build: String? = null) =
        HostIdentity(code, name, files, build).value

    @Test fun everyFieldCounts() {
        val variants = listOf(
            id(), id(code = 2), id(name = "9.3"), id(build = "b"), id(files = listOf(a)), id(files = listOf(a, b, b.copy(path = "/patch.dex"))),
        ) + listOf(a.copy(device = 0), a.copy(inode = 0), a.copy(size = 0), a.copy(mtime = 0), a.copy(ctime = 0)).map { id(files = listOf(it, b)) }
        assertEquals(variants.size, variants.toSet().size)
        assertEquals(64, id()!!.length)
    }

    @Test fun fileOrderDoesNotMatter() = assertEquals(id(), id(files = listOf(b, a)))

    @Test fun fieldsCannotRunTogether() = assertNotEquals(id(code = 1, name = "1.0"), id(code = 11, name = ".0"))

    @Test fun unreadableFilesMeanUnknown() {
        assertNull(id(files = null))
        assertNull(id(files = emptyList()))
    }
}
