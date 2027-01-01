package me.dartcv.nuke.runtime.config

import org.junit.Assert.assertEquals
import org.junit.Test

class ModuleConfigTest {
    @Test fun languageDefaultsToSystem() {
        assertEquals(UiLanguage.SYSTEM, ModuleConfig.EMPTY.language)
        assertEquals(UiLanguage.ZH_HANT, ModuleConfig.EMPTY.copy(global = mapOf("ui.language" to "zh-Hant")).language)
        assertEquals(UiLanguage.SYSTEM, ModuleConfig.EMPTY.copy(global = mapOf("ui.language" to "fr")).language)
    }
}
