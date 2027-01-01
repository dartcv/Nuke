package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildIdTest {
    private val files = mapOf("a/src/main/A.kt" to "x".toByteArray(), "b/build.gradle.kts" to "y".toByteArray())

    @Test fun formatAndDeterminism() {
        val id = BuildId.compute("0.1.0", "1", files)
        assertTrue(id, Regex("""0\.1\.0\+1-[0-9a-f]{12}""").matches(id))
        assertEquals(id, BuildId.compute("0.1.0", "1", files.entries.reversed().associate { it.toPair() }))
    }

    @Test fun contentOrPathChangesTheId() {
        val id = BuildId.compute("0.1.0", "1", files)
        assertNotEquals(id, BuildId.compute("0.1.0", "1", files + ("a/src/main/A.kt" to "z".toByteArray())))
        assertNotEquals(id, BuildId.compute("0.1.0", "1", mapOf("c/A.kt" to "x".toByteArray(), "b/build.gradle.kts" to "y".toByteArray())))
    }

    @Test fun kotlinConstant() =
        assertTrue(BuildId.kotlin("0.1.0+1-abc").contains("internal const val BUILD_ID = \"0.1.0+1-abc\""))
}
