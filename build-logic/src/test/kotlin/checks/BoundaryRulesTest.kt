package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundaryRulesTest {
    private val host = listOf("com.tencent.")
    private fun dep(configuration: String, notation: String) = DeclaredDependency(configuration, notation)
    private fun deps(module: String, vararg d: DeclaredDependency) = BoundaryRules.dependencyViolations(module, d.toList())

    @Test fun allowedDependenciesPass() =
        assertEquals(emptyList<String>(), deps(":query", dep("api", ":core:runtime"), dep("implementation", ":core:host")))

    @Test fun featureMustNotReachCapabilityImpl() {
        val v = deps(":feature", dep("implementation", ":capability:impl"))
        assertTrue(v.single().contains(":feature") && v.single().contains(":capability:impl"))
    }

    @Test fun frameworkApisOnlyCompileOnlyInLoader() {
        assertEquals(emptyList<String>(), deps(":core:loader", dep("compileOnly", "de.robv.android.xposed:api"), dep("compileOnly", "io.github.libxposed:api")))
        assertEquals(1, deps(":core:loader", dep("implementation", "io.github.libxposed:api")).size)
        assertEquals(1, deps(":feature", dep("compileOnly", "de.robv.android.xposed:api")).size)
    }

    @Test fun theAppHasTheFrameworkApisForR8Only() {
        assertEquals(emptyList<String>(), deps(":app", dep("compileOnly", "de.robv.android.xposed:api"), dep("compileOnly", "io.github.libxposed:api")))
        assertEquals(1, BoundaryRules.importViolations(":app", host, "A.kt", "import io.github.libxposed.api.XposedModule\n").size)
    }

    @Test fun onlyTheAppMayUseTheServiceOfAFramework() {
        val service = dep("implementation", "io.github.libxposed:service")
        val src = "import io.github.libxposed.service.XposedService\n"
        assertEquals(emptyList<String>(), deps(":app", service) + BoundaryRules.importViolations(":app", host, "A.kt", src))
        assertEquals(2, (deps(":core:loader", service) + BoundaryRules.importViolations(":core:loader", host, "A.kt", src)).size)
        assertEquals(1, deps(":app", dep("implementation", "io.github.libxposed:api")).size)
    }

    @Test fun testConfigurationsAreIgnored() =
        assertEquals(emptyList<String>(), deps(":feature", dep("testImplementation", ":capability:impl")))

    @Test fun appMayDependOnEveryModule() {
        val all = (BoundaryRules.ALLOWED.keys - ":app").map { dep("implementation", it) }
        assertEquals(emptyList<String>(), BoundaryRules.dependencyViolations(":app", all))
    }

    @Test fun unknownModuleFails() = assertTrue(deps(":newmodule").single().contains("BoundaryRules.ALLOWED"))

    @Test fun frameworkImportsOnlyInLoader() {
        val src = "package a\nimport de.robv.android.xposed.XposedBridge\n"
        assertEquals(1, BoundaryRules.importViolations(":core:host", host, "A.kt", src).size)
        assertEquals(emptyList<String>(), BoundaryRules.importViolations(":core:loader", host, "A.kt", src))
    }

    @Test fun hostImportsAreRefused() {
        val src = "import com.tencent.mm.app.Application\nimport com.tencent.xweb.WebView as Browser\n"
        assertEquals(2, BoundaryRules.importViolations(":capability:impl", host, "B.kt", src).size)
    }

    @Test fun javaStaticImportsAreChecked() = assertEquals(1,
        BoundaryRules.importViolations(":query", host, "C.java", "import static de.robv.android.xposed.XposedHelpers.findClass;\n").size)

    @Test fun hostPrefixFileSkipsCommentsAndBlanks() =
        assertEquals(listOf("com.example.", "org.example."), BoundaryRules.parseHostPrefixes("# c\n\ncom.example.\r\norg.example.\n"))
}
