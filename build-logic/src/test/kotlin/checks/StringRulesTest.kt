package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StringRulesTest {
    private fun s(key: String, text: String, translatable: Boolean = true, formatted: Boolean = true) = StringEntry(key, text, translatable, formatted)
    private fun dir(vararg e: StringEntry, other: List<String> = emptyList()) = ParsedValues(e.toList(), other)
    private val hans = dir(s("app_name", "Nuke", translatable = false), s("greeting", "你好，%1\$s"))
    private val hant = dir(s("greeting", "你好，%1\$s"))

    @Test fun placeholdersArePositional() {
        assertEquals(setOf("1\$s", "2\$d"), StringRules.placeholders("%1\$s 有 %2\$d 条").positional)
        assertEquals(listOf("%d"), StringRules.placeholders("共 %d 条").unpositioned)
        assertEquals(Placeholders(emptySet(), emptyList()), StringRules.placeholders("100%% 完成"))
    }

    @Test fun matchingLocalesPass() =
        assertEquals(emptyList<String>(), StringRules.checkLocales(mapOf("values" to hans, "values-b+zh+Hant" to hant)))

    @Test fun missingTranslationFails() {
        val v = StringRules.checkLocales(mapOf("values" to hans, "values-b+zh+Hant" to dir())).single()
        assertTrue(v.contains("greeting") && v.contains("values-b+zh+Hant"))
    }

    @Test fun extraKeyInTranslationFails() = assertEquals(1, StringRules.checkLocales(
        mapOf("values" to hans, "values-b+zh+Hant" to dir(s("greeting", "你好，%1\$s"), s("extra", "多")))).size)

    @Test fun nonTranslatableKeyMustNotBeTranslated() = assertEquals(1, StringRules.checkLocales(
        mapOf("values" to hans, "values-b+zh+Hant" to dir(s("greeting", "你好，%1\$s"), s("app_name", "Nuke")))).size)

    @Test fun placeholderMismatchFails() = assertEquals(1, StringRules.checkLocales(
        mapOf("values" to hans, "values-b+zh+Hant" to dir(s("greeting", "你好，%1\$d")))).size)

    @Test fun unpositionedPlaceholderFails() =
        assertTrue(StringRules.checkLocales(mapOf("values" to dir(s("count", "共 %d 条")))).single().contains("%d"))

    @Test fun quotesNeedABackslash() {
        assertEquals(emptyList<String>(), StringRules.checkLocales(mapOf("values" to dir(s("a", "it\\'s \\\"x\\\"")))))
        for (text in listOf("it's", "say \"x")) assertTrue(StringRules.checkLocales(mapOf("values" to dir(s("a", text)))).single().contains("quote"))
    }

    @Test fun formattedFalseSkipsPlaceholderRules() = assertEquals(emptyList<String>(), StringRules.checkLocales(
        mapOf("values" to dir(s("p", "100%", formatted = false)), "values-b+zh+Hant" to dir(s("p", "100%")))))

    @Test fun regionalLocaleMayBePartial() {
        val both = dir(s("greeting", "你好，%1\$s"), s("bye", "再见"))
        assertEquals(emptyList<String>(), StringRules.checkLocales(
            mapOf("values" to both, "values-b+zh+Hant" to both, "values-b+zh+Hant+HK" to dir(s("bye", "拜拜")))))
        assertTrue(StringRules.isPartialLocale("values-zh-rTW"))
        assertFalse(StringRules.isPartialLocale("values-b+zh+Hant"))
    }

    @Test fun onlyStringElementsAndSnakeCaseKeys() {
        assertEquals(1, StringRules.checkLocales(mapOf("values" to dir(other = listOf("plurals:n")))).size)
        assertEquals(1, StringRules.checkLocales(mapOf("values" to dir(s("AppName", "x")))).size)
    }

    @Test fun requiredKeysMustExist() {
        assertEquals(setOf("feature_x_title"), StringRules.parseRequiredKeys("# derived\n\nfeature_x_title\r\n"))
        assertTrue(StringRules.checkRequired(setOf("greeting"), setOf("greeting", "feature_x_title")).single().contains("feature_x_title"))
    }

    @Test fun stringResourcesOutsideI18nFail() = assertTrue(StringRules.checkForeignResources(mapOf(
        "ui/src/main/res/values/strings.xml" to "<resources><string name=\"x\">y</string></resources>",
        "app/src/main/res/values/colors.xml" to "<resources><color name=\"c\">#fff</color></resources>",
    )).single().contains("ui/src/main/res/values/strings.xml"))
}
