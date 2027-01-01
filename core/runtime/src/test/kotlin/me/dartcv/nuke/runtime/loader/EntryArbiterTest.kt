package me.dartcv.nuke.runtime.loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Properties

class EntryArbiterTest {
    private val props = Properties()

    @Test fun firstClaimWins() {
        val xp = EntryArbiter(LoaderKind.XPOSED82, 7, props)
        val modern = EntryArbiter(LoaderKind.LIBXPOSED102, 7, props)
        assertTrue(xp.claim())
        assertFalse(modern.claim())
        assertEquals("XPOSED82@7", props.getProperty(EntryArbiter.KEY))
    }

    @Test fun claimIsStableForTheWinner() {
        val xp = EntryArbiter(LoaderKind.XPOSED82, 7, props)
        assertTrue(xp.claim())
        assertTrue(xp.claim())
    }

    @Test fun sameKindInAnotherClassLoaderDoesNotAlsoWin() {
        assertTrue(EntryArbiter(LoaderKind.XPOSED82, 7, props).claim())
        assertFalse(EntryArbiter(LoaderKind.XPOSED82, 7, props).claim())
    }

    @Test fun existingValueIsNeverOverwritten() {
        props.setProperty(EntryArbiter.KEY, "junk")
        assertFalse(EntryArbiter(LoaderKind.LIBXPOSED102, 7, props).claim())
        assertEquals("junk", props.getProperty(EntryArbiter.KEY))
    }
}
