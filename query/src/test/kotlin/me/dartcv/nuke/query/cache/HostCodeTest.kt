package me.dartcv.nuke.query.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostCodeTest {
    private fun stat(path: String) = CodeFile(path, 1, 2, 3, 4, 5)

    @Test fun collectsApksAndPatchesOnce() {
        val files = HostCode.files(listOf("/base.apk", "/split.apk"), { listOf("/base.apk", "/patch.dex") }, ::stat)
        assertEquals(listOf("/base.apk", "/split.apk", "/patch.dex"), files?.map { it.path })
    }

    @Test fun anythingUnreadableMeansUnknown() {
        assertNull(HostCode.files(listOf("/base.apk"), { throw NoSuchFieldException() }, ::stat))
        assertNull(HostCode.files(listOf("/base.apk"), { listOf(null) }, ::stat))
        assertNull(HostCode.files(listOf("/base.apk"), { emptyList() }) { throw java.io.IOException() })
    }
}
