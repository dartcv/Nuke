package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class NoQrLimitTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun read(page: Any?, text: String, mode: Int, source: Int, scene: Int, more: String) = Unit
    }

    private val number = Int::class.javaPrimitiveType
    private val read = Host::class.java.getDeclaredMethod("read", Any::class.java, String::class.java, number, number, number, String::class.java)
    private val scope = FakeScope(mapOf(SystemQueries.ReadCode to read)).install(NoQrLimit)

    private fun seen(source: Int, scene: Int): Any? = scope.call(read, null, "code", 1, source, scene, "type", receiver = Host()) { it.drop(1) }

    @Test fun picturesPassForTheCamera() {
        assertEquals("the album", listOf("code", 1, 0, 4, "type"), seen(1, 34))
        assertEquals("a picture in a chat", listOf("code", 1, 0, 4, "type"), seen(4, 37))
    }

    @Test fun otherCodesStayAsTheyAre() {
        assertEquals(listOf("code", 1, 0, 4, "type"), seen(0, 4))
        assertEquals("a link of a mini program", listOf("code", 1, 5, 47, "type"), seen(5, 47))
    }
}
