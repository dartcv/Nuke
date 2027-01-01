package me.dartcv.nuke.ksp

import me.dartcv.nuke.runtime.annotation.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AggregateProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val catalogFile = "kotlin/me/dartcv/nuke/generated/app/ModuleCatalog.kt"

    private fun run(vararg sources: Pair<String, String>) = KspHarness(tmp.root)
        .run(mapOf(Fixtures.FEATURE_API, *sources), mapOf("nuke.module" to "app", "nuke.mode" to "aggregate"))

    private fun local(id: String) = "Local.kt" to """
        package fixture.app
        import me.dartcv.nuke.feature.api.*
        import me.dartcv.nuke.runtime.annotation.*
        @Feature(id = "$id", category = Category.OTHER)
        object Local : FeatureEntry { override fun FeatureScope.install() {} }
    """.trimIndent()

    @Test fun catalogMergesLibraryAndLocalRegistries() {
        val r = run(local("dev.local"))
        assertTrue(r.errors.toString(), r.ok)
        val catalog = r.files.getValue(catalogFile)
        assertTrue(catalog, catalog.contains("fixture.library.GeneratedFeatures.descriptors"))
        assertTrue(catalog, catalog.contains("me.dartcv.nuke.generated.app.GeneratedFeatures.descriptors"))
        assertFalse(r.files.keys.any { it.contains("generated/index/") })
    }

    @Test fun requiredStringsIncludeIndexesLocalFeaturesAndCategories() {
        val keys = run(local("dev.local")).files.getValue("resources/required-strings.txt").lines()
            .filterNot { it.startsWith("#") || it.isBlank() }
        assertEquals(keys.sorted(), keys)
        assertTrue(keys.containsAll(listOf("feature_misc_library_title", "feature_dev_local_desc", "category_chat", "category_system")))
        assertEquals(Category.entries.size, keys.count { it.startsWith("category_") })
    }

    @Test fun catalogJsonListsFeaturesById() {
        val json = run(local("dev.local")).files.getValue("resources/catalog.json")
        assertTrue(json, json.startsWith("{\"version\":1,\"features\":[{\"id\":\"dev.local\""))
        assertTrue(json, json.contains("{\"id\":\"misc.library\""))
    }

    @Test fun catalogListsLibraryQueries() {
        val r = run(local("dev.local"))
        val catalog = r.files.getValue(catalogFile)
        assertTrue(catalog, catalog.contains("val queries: List<QueryNode> = listOf(\n        fixture.library.GeneratedQueries.nodes,\n"))
        assertEquals(listOf("Query lib.Unused is not used by any feature or query"), r.warnings.filter { it.startsWith("Query") })
    }

    @Test fun catalogJsonTellsWhatEachQueryLocks() {
        val json = run().files.getValue("resources/catalog.json")
        assertTrue(json, json.contains("{\"id\":\"lib.Base\",\"module\":\"library\",\"dependsOn\":[],\"locks\":[\"misc.library\"]}"))
        assertTrue(json, json.contains("{\"id\":\"lib.Derived\",\"module\":\"library\",\"dependsOn\":[\"lib.Base\"],\"locks\":[\"misc.library\"]}"))
        assertTrue(json, json.contains("{\"id\":\"lib.Extra\",\"module\":\"library\",\"dependsOn\":[],\"locks\":[]}"))
    }

    @Test fun queriesMustBeUniqueAndKnown() {
        val index = AggregateOutput.local("a", emptyList()).copy(queries = listOf("m.A"), uses = listOf("x.y>m.A", "x.y?m.B"))
        assertEquals(listOf("Duplicate query id \"m.A\" in modules a, b"), AggregateOutput.duplicateIds(listOf(index, index.copy(module = "b"))))
        assertEquals(listOf("x.y uses the unknown query m.B"), AggregateOutput.unknownQueries(listOf(index)))
    }

    @Test fun duplicateAcrossModulesFails() {
        val r = run(local("misc.library"))
        assertFalse(r.ok)
        assertTrue(r.errors.toString(), r.errors.any { it.contains("Duplicate feature id \"misc.library\" in modules app, library") })
        assertTrue(r.files.isEmpty())
    }

    @Test fun sharedStringKeysAcrossModulesFail() {
        val r = run(local("misc.x"), "Clash.kt" to local("misc_library.x").second.replace("object Local", "object Clash"))
        assertTrue(r.errors.toString(), r.ok)
        val index = AggregateOutput.local("a", emptyList()).copy(features = listOf("a.b_c"), strings = listOf("feature_a_b_c_title"))
        assertEquals(
            listOf("String key \"feature_a_b_c_title\" is derived in modules a, b"),
            AggregateOutput.sharedStrings(listOf(index, index.copy(module = "b", features = listOf("a_b.c")))),
        )
    }

    @Test fun noLocalFeaturesStillAggregates() {
        val r = run()
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue(catalogFile).contains("fixture.library.GeneratedFeatures.descriptors"))
    }
}
