package me.dartcv.nuke.host.resources

import me.dartcv.nuke.runtime.config.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ModuleResourcesTest {
    @Test fun trailingNewlineMatches() = assertTrue(ModuleResources.buildIdMatches("0.1.0+1-abc", "0.1.0+1-abc\n"))

    @Test fun mismatchIsRejected() {
        assertFalse(ModuleResources.buildIdMatches("0.1.0+1-abc", "0.1.0+1-def\n"))
        assertFalse(ModuleResources.buildIdMatches("0.1.0+1-abc", null))
    }

    @Test fun languageLocales() {
        val system = Locale.forLanguageTag("zh-TW")
        assertEquals(system, ModuleResources.localeFor(UiLanguage.SYSTEM, system))
        assertEquals("Hant", ModuleResources.localeFor(UiLanguage.ZH_HANT, Locale.CHINA).script)
        assertEquals("Hans", ModuleResources.localeFor(UiLanguage.ZH_HANS, system).script)
        assertEquals("en", ModuleResources.localeFor(UiLanguage.EN, system).language)
    }

    @Test fun systemLanguageHasNoOverride() {
        assertNull(ModuleResources.overrideFor(UiLanguage.SYSTEM))
        assertNotNull(ModuleResources.overrideFor(UiLanguage.ZH_HANT))
    }
}
