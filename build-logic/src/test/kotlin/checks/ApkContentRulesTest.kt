package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkContentRulesTest {
    private val host = listOf("com.tencent.")
    private fun classes(vararg c: String) = ApkContentRules.violations(listOf("classes.dex"), c.toList(), host)

    @Test fun ownAndKotlinClassesPass() =
        assertEquals(emptyList<String>(), classes("Lnk/a;", "Lkotlin/Unit;", "Lme/dartcv/nuke/X;"))
    @Test fun bannedLibrariesFailOncePerPrefix() = assertEquals(5, classes(
        "Landroidx/core/A;", "Landroidx/core/B;", "Lkotlinx/coroutines/C;", "Lokhttp3/D;", "Lcom/google/gson/E;", "Lorg/lsposed/hiddenapibypass/F;").size)
    @Test fun frameworkAndHostClassesFail() = assertEquals(3, classes(
        "Lde/robv/android/xposed/XposedBridge;", "Lio/github/libxposed/api/XposedModule;", "Lcom/tencent/mm/app/Application;").size)
    @Test fun kotlinLeftoversFail() = assertEquals(4, ApkContentRules.violations(listOf(
        "kotlin/collections/collections.kotlin_builtins", "META-INF/core_release.kotlin_module", "DebugProbesKt.bin",
        "META-INF/androidx.core_core.version", "classes.dex"), emptyList(), host).size)
    @Test fun kspReportsFail() = assertEquals(2, ApkContentRules.violations(
        listOf("catalog.json", "required-strings.txt", "assets/catalog.json"), emptyList(), host).size)
    @Test fun hostPrefixesBecomeDescriptors() =
        assertEquals(listOf("Lcom/example/", "Lorg/"), ApkContentRules.descriptorPrefixes(listOf("com.example.", "org.")))

    private val scope = HostScopeSpec("com.tencent.mm", listOf("com.tencent.mm"))
    private val entryClasses = EntryMetadata.CLASSES.map { "L${it.replace('.', '/')};" }
    private fun metadataFiles() = EntryMetadata.apkFiles(scope) + (BuildId.ASSET to "0.1.0+1-0123456789ab\n") +
        EntryMetadata.INSTALLER_FILES.associateWith { "x" }

    @Test fun completeEntryMetadataPasses() {
        val files = metadataFiles()
        assertEquals(emptyList<String>(), ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses, scope))
    }

    @Test fun missingOrWrongMetadataFailsByPath() {
        val files = metadataFiles() - "META-INF/xposed/java_init.list" + ("META-INF/xposed/scope.list" to "other\n")
        val v = ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses, scope)
        assertEquals(2, v.size)
        assertTrue(v.any { "java_init.list" in it })
        assertTrue(v.any { "scope.list" in it })
    }

    @Test fun missingEntryClassFails() {
        val files = metadataFiles()
        assertTrue(ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses.drop(1), scope).single().contains("Xposed82Entry"))
    }

    @Test fun missingInstallerFilesFail() {
        for (path in listOf("module.prop", "customize.sh", "zygisk/arm64-v8a")) {
            val files = metadataFiles() - path
            assertTrue(ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses, scope).single().endsWith(path))
        }
    }

    @Test fun namesForNativeCodeMustStay() {
        val classes = EntryMetadata.NATIVE_NAMES.map { (type, methods) -> DexClass("L${type.replace('.', '/')};", null, false, emptyList(), emptyList(), methods) }
        assertEquals(emptyList<String>(), ApkContentRules.missingNativeNames(classes))
        assertEquals(1, ApkContentRules.missingNativeNames(classes.drop(1)).size)
        val renamed = DexClass(classes[0].name, null, false, emptyList(), emptyList(), listOf("a"))
        assertTrue(ApkContentRules.missingNativeNames(classes.drop(1) + renamed).single().contains("bootstrap"))
    }

    @Test fun callsToTheFrameworksMustStay() {
        val calls = EntryMetadata.FRAMEWORK_CALLS.toSet()
        assertEquals(emptyList<String>(), ApkContentRules.missingFrameworkCalls(calls + "Lnk/a;.b"))
        assertTrue(ApkContentRules.missingFrameworkCalls(calls - calls.last()).single().contains(calls.last()))
    }

    @Test fun missingBuildIdFails() {
        val files = metadataFiles() - BuildId.ASSET
        assertTrue(ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses, scope).single().contains("build-id"))
    }

    @Test fun blankBuildIdFails() {
        val files = metadataFiles() + (BuildId.ASSET to "\n")
        assertTrue(ApkContentRules.entryViolations(files.keys.toList(), files, entryClasses, scope).single().contains("build-id"))
    }

    private fun manifest(vararg metaData: String) = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="me.dartcv.nuke">
    <application android:label="@string/app_name">
        ${metaData.joinToString("\n        ")}
    </application>
</manifest>
"""
    private val goodMetaData = arrayOf(
        """<meta-data android:name="xposedmodule" android:value="true" />""",
        """<meta-data android:name="xposedminversion" android:value="82" />""",
        """<meta-data android:name="xposeddescription" android:value="@string/module_description" />""",
        """<meta-data android:name="xposedscope" android:resource="@array/xposed_scope" />""",
    )

    @Test fun completeManifestMetaDataPasses() =
        assertEquals(emptyList<String>(), ApkContentRules.manifestViolations(manifest(*goodMetaData)))

    @Test fun missingOrRetargetedManifestMetaDataFailsByName() {
        val v = ApkContentRules.manifestViolations(manifest(
            goodMetaData[1], goodMetaData[2],
            """<meta-data android:name="xposedscope" android:resource="@array/other" />""",
        ))
        assertEquals(2, v.size)
        assertTrue(v.any { "xposedmodule" in it })
        assertTrue(v.any { "xposedscope" in it })
    }
}
