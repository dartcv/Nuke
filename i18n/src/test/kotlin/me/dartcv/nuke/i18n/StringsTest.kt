package me.dartcv.nuke.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class StringsTest {
    @Test fun getBeforeInstallFails() {
        assertFalse(Strings.isReady)
        assertThrows(IllegalStateException::class.java) { Strings.get(R.string.module_description) }
    }

    @Test fun stringTableResolvesKnownKeys() {
        assertEquals(R.string.module_description, StringTable.id("module_description"))
        assertEquals(0, StringTable.id("missing_key"))
    }

    @Test fun byNameRejectsUnknownKeys() {
        assertThrows(IllegalArgumentException::class.java) { Strings.byName("missing_key") }
        assertThrows(IllegalStateException::class.java) { Strings.byName("module_description") }
    }
}
