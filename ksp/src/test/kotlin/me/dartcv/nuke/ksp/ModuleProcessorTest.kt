package me.dartcv.nuke.ksp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModuleProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(vararg sources: Pair<String, String>) =
        KspHarness(tmp.root).run(mapOf(Fixtures.FEATURE_API, *sources), mapOf("nuke.module" to "feature"))

    private val autoRead = "AutoRead.kt" to """
        package fixture.chat
        import me.dartcv.nuke.feature.api.*
        import me.dartcv.nuke.runtime.annotation.*
        @Feature(id = "chat.auto_read", category = Category.CHAT, hotToggle = true)
        object AutoRead : FeatureEntry {
            enum class Mode { ALL, WHITELIST }
            val mode = enumOption(Mode.ALL)
            val maxCount = intOption(5, 1..10)
            override fun FeatureScope.install() {}
        }
    """.trimIndent()

    @Test fun objectFeatureGeneratesRegistryAndIndex() {
        val r = run(autoRead)
        assertTrue(r.errors.toString(), r.ok)
        val registry = r.files.getValue("kotlin/me/dartcv/nuke/generated/feature/GeneratedFeatures.kt")
        assertTrue(registry, registry.contains("\"chat.auto_read\""))
        assertTrue(registry, registry.contains("OptionSpec(\"max_count\", OptionKind.INT"))
        assertTrue(registry, registry.contains("factory = { fixture.chat.AutoRead }"))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/FeatureIndex.kt")
        assertTrue(index, index.contains("\"option_chat_auto_read_mode_whitelist\""))
        assertTrue(index, index.contains("registry = \"me.dartcv.nuke.generated.feature.GeneratedFeatures\""))
    }

    @Test fun multipleChoiceAndDefaultSwitchReachTheRegistry() {
        val r = run("B.kt" to feature("misc.b", "class B", "enum class Mode { ALL, SOME }; val modes = enumSetOption(Mode.ALL)")
            .replace("Category.OTHER)", "Category.OTHER, defaultEnabled = true)"))
        assertTrue(r.errors.toString(), r.ok)
        val generated = r.files.getValue(registry)
        assertTrue(generated, generated.contains("OptionSpec(\"modes\", OptionKind.ENUM_SET, listOf(\"ALL\", \"SOME\"))"))
        assertTrue(generated, generated.contains("defaultEnabled = true"))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/FeatureIndex.kt")
        assertTrue(index, index.contains("\"option_misc_b_modes_some\""))
        assertTrue(index, index.contains("\\\"defaultEnabled\\\":true"))
    }

    @Test fun classFeatureUsesItsConstructor() {
        val r = run(
            "B.kt" to """
                package fixture
                import me.dartcv.nuke.feature.api.*
                import me.dartcv.nuke.runtime.annotation.*
                @Feature(id = "misc.b", category = Category.OTHER)
                class B : FeatureEntry { val on = boolOption(); override fun FeatureScope.install() {} }
            """.trimIndent(),
        )
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue("kotlin/me/dartcv/nuke/generated/feature/GeneratedFeatures.kt").contains("factory = { fixture.B() }"))
    }

    @Test fun invalidIdFails() = assertError("misc.Bad", "@Feature id \"misc.Bad\" must be <domain>.<name> in lower snake case")

    @Test fun abstractClassFails() = assertError("misc.b", "@Feature fixture.B must not be abstract", modifier = "abstract class B")

    @Test fun aButtonIsAnOption() {
        val r = run("B.kt" to feature("misc.b", "class B", "val cleanUp = actionOption()"))
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue(registry).contains("OptionSpec(\"clean_up\", OptionKind.ACTION, emptyList())"))
        assertTrue(r.files.getValue("kotlin/me/dartcv/nuke/generated/index/FeatureIndex.kt").contains("\"option_misc_b_clean_up_title\""))
    }

    @Test fun privateOptionFails() = assertError("misc.b", "fixture.B.on option must not be private", body = "private val on = boolOption()")

    @Test fun varOptionFails() = assertError("misc.b", "fixture.B.on option must be a val", body = "var on = boolOption()")

    @Test fun optionsMustNameTheirKind() {
        val message = "fixture.B.on option must be declared as one of BoolOption, IntOption, StringOption, SecretOption"
        assertError("misc.b", message, body = "val on: Option<Boolean> = boolOption()")
        assertError("misc.b", message, body = "val on: Option<*> = boolOption()")
    }

    @Test fun aliasedOptionTypesAreCollected() {
        val r = run("B.kt" to feature("misc.b", "class B", "val on: Flag = boolOption()") + "\ntypealias Flag = BoolOption\n")
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue(registry).contains("OptionSpec(\"on\", OptionKind.BOOL"))
    }

    @Test fun optionsGeneratedCodeCannotReadFail() {
        assertError("misc.b", "fixture.B.on option must not be private or protected", "open class B", "protected val on = boolOption()")
        assertError("misc.b", "fixture.B.on option must not be nullable", body = "val on: BoolOption? = boolOption()")
        assertError("misc.b", "fixture.B.on option must not be an extension property", body = "val String.on: BoolOption get() = boolOption()")
        assertError("misc.b", "fixture.B.on option must be stored, not computed by a getter", body = "val on get() = boolOption()")
    }

    @Test fun classesGeneratedCodeCannotReachFail() {
        assertError("misc.b", "@Feature fixture.B must have a no-argument constructor", "open class B protected constructor()")
        val r = run("B.kt" to feature("misc.b", "open class Outer { @Feature(id = \"misc.c\", category = Category.OTHER) protected object C", "")
            .replaceFirst("@Feature(id = \"misc.b\", category = Category.OTHER)", "") + "}")
        assertTrue(r.errors.toString(), r.errors.any { it.contains("@Feature fixture.Outer.C must not be private or protected") })
    }

    @Test fun keywordNamesAreEscaped() {
        val r = run("B.kt" to feature("misc.b", "class B", "val `in` = boolOption()"))
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue(registry).contains("listOf(it.`in`)"))
    }

    @Test fun sharedStringKeysFail() {
        val a = "A.kt" to feature("chat.b_c", "class A", "")
        val b = "B.kt" to feature("chat_b.c", "class B", "")
        val r = run(a, b)
        assertTrue(r.errors.toString(), r.errors.any {
            it.contains("String key \"feature_chat_b_c_title\" is derived by feature chat.b_c and feature chat_b.c")
        })
        assertError(
            "misc.b", "String key \"option_misc_b_mode_title\" is derived by option misc.b.mode and value misc.b.mode.TITLE",
            body = "enum class Mode { TITLE }; val mode = enumOption(Mode.TITLE)",
        )
    }

    @Test fun duplicateIdsFail() {
        val r = run(autoRead, "Other.kt" to autoRead.second.replace("object AutoRead", "object Other"))
        assertFalse(r.ok)
        assertTrue(
            r.errors.toString(),
            r.errors.any { it.contains("Duplicate feature id \"chat.auto_read\": fixture.chat.AutoRead, fixture.chat.Other") },
        )
        assertTrue(r.files.keys.none { it.endsWith(".kt") })
    }

    @Test fun noFeaturesGeneratesNothing() = assertTrue(run().files.isEmpty())

    private val registry = "kotlin/me/dartcv/nuke/generated/feature/GeneratedFeatures.kt"

    private fun feature(id: String, modifier: String, body: String) = """
        package fixture
        import me.dartcv.nuke.feature.api.*
        import me.dartcv.nuke.runtime.annotation.*
        @Feature(id = "$id", category = Category.OTHER)
        $modifier : FeatureEntry { $body
            override fun FeatureScope.install() {} }
    """.trimIndent()

    private fun assertError(id: String, message: String, modifier: String = "class B", body: String = "val on = boolOption()") {
        val r = run("B.kt" to feature(id, modifier, body))
        assertFalse(r.ok)
        assertTrue(r.errors.toString(), r.errors.any { it.contains(message) })
    }
}
