package me.dartcv.nuke.feature.other

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanWebTest {
    @Test fun splitsPathAndQuery() {
        assertEquals("/api/info" to "", splitTarget("/api/info"))
        assertEquals("/api/info" to "token=a%20b" , splitTarget("/api/info?token=a%20b"))
        assertEquals("/x" to "a=1", splitTarget("/x?a=1#frag"))
    }

    @Test fun readsTokenOnlyWhenPresent() {
        assertEquals("abc", tokenOf("token=abc&x=1"))
        assertEquals("abc", tokenOf("x=1&token=abc"))
        assertNull(tokenOf("x=1"))
        assertNull(tokenOf("token="))
    }

    @Test fun predictiveFlagsEnableAndRemoveDisable() {
        assertEquals(1 shl 2, enabledActivityFlags(0))
        assertEquals((1 shl 2) or 1, enabledActivityFlags((1 shl 3) or 1))
    }
}
