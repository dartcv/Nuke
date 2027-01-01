package conventions

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SigningSourceTest {
    private val root = File("/repo")
    private val props = mapOf(
        "signing.storeFile" to "keys/release.jks", "signing.storePassword" to "sp",
        "signing.keyAlias" to "nk", "signing.keyPassword" to "kp")
    private val env = mapOf(
        "NUKE_SIGNING_STORE_FILE" to "/abs/k.jks", "NUKE_SIGNING_STORE_PASSWORD" to "a",
        "NUKE_SIGNING_KEY_ALIAS" to "b", "NUKE_SIGNING_KEY_PASSWORD" to "c")

    @Test fun nothingConfiguredMeansUnsigned() = assertNull(SigningSource.resolve(emptyMap(), emptyMap(), root))

    @Test fun localPropertiesWinAndRelativePathsResolveAgainstRoot() {
        val info = SigningSource.resolve(props, env, root)!!
        assertEquals(File("/repo/keys/release.jks"), info.storeFile)
        assertEquals("nk", info.keyAlias)
    }

    @Test fun environmentIsUsedWhenLocalPropertiesHaveNone() =
        assertEquals(File("/abs/k.jks"), SigningSource.resolve(emptyMap(), env, root)!!.storeFile)

    @Test fun partialConfigurationFailsAndNamesMissingKeys() {
        val e = assertThrows(IllegalStateException::class.java) {
            SigningSource.resolve(props - "signing.keyPassword", emptyMap(), root)
        }
        assertTrue(e.message!!.contains("signing.keyPassword"))
    }

    @Test fun blankCountsAsMissing() {
        val e = assertThrows(IllegalStateException::class.java) {
            SigningSource.resolve(props + ("signing.keyAlias" to "  "), emptyMap(), root)
        }
        assertTrue(e.message!!.contains("signing.keyAlias"))
    }
}
