package checks

/** A dependency as declared in a build script: a project path such as ":core:host", or "group:name". */
data class DeclaredDependency(val configuration: String, val notation: String)

object BoundaryRules {
    val CHECKED_CONFIGURATIONS: Set<String> = setOf("api", "implementation", "compileOnly", "runtimeOnly")
    val FRAMEWORK_PACKAGES: List<String> = listOf("de.robv.android.xposed.", "io.github.libxposed.")
    val FRAMEWORK_GROUPS: Set<String> = setOf("de.robv.android.xposed", "io.github.libxposed")

    /** Tells the module's own app what a framework does with the module. It is no API that a framework provides. */
    private const val SERVICE = "io.github.libxposed:service"
    private const val SERVICE_PACKAGE = "io.github.libxposed.service."
    private const val APP = ":app"

    private const val LOADER = ":core:loader"

    private val MODULES: Map<String, Set<String>> = mapOf(
        ":core:runtime" to setOf(),
        ":core:loader" to setOf(":core:runtime"),
        ":core:host" to setOf(":core:runtime", ":i18n"),
        ":i18n" to setOf(),
        ":query" to setOf(":core:runtime", ":core:host"),
        ":protocol:codec" to setOf(),
        ":protocol:transport" to setOf(":protocol:codec", ":core:runtime", ":core:host", ":query"),
        ":capability:api" to setOf(":core:runtime"),
        ":capability:runtime" to setOf(":capability:api", ":core:runtime"),
        ":capability:impl" to setOf(
            ":capability:api", ":core:runtime", ":core:host", ":query", ":protocol:codec", ":protocol:transport",
        ),
        ":feature:api" to setOf(":capability:api", ":core:runtime", ":core:host", ":query", ":i18n"),
        ":feature" to setOf(":feature:api"),
        ":mcp" to setOf(":capability:api", ":core:runtime"),
        ":ui" to setOf(":feature:api"),
        ":ksp" to setOf(),
    )

    /** Allowed project dependencies per module, as in docs/02 §2. `:app` may depend on every other module. */
    val ALLOWED: Map<String, Set<String>> = MODULES + (APP to MODULES.keys)

    fun parseHostPrefixes(text: String): List<String> =
        text.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }

    fun dependencyViolations(module: String, deps: List<DeclaredDependency>): List<String> {
        val allowed = ALLOWED[module]
            ?: return listOf("$module is not in BoundaryRules.ALLOWED; add it there and to docs/02 §2 before using it")
        val violations = mutableListOf<String>()
        for (dep in deps.filter { it.configuration in CHECKED_CONFIGURATIONS }) {
            val target = dep.notation
            if (target.startsWith(":")) {
                if (target !in allowed) {
                    violations += "$module must not depend on $target (${dep.configuration})"
                }
            } else if (target == SERVICE) {
                if (module != APP) violations += "$module must not depend on $target (${dep.configuration}); only $APP may"
            } else if (target.substringBefore(':') in FRAMEWORK_GROUPS) {
                // :app compiles nothing against them, which importViolations sees to; R8 needs them there.
                if (module != LOADER && module != APP) {
                    violations += "$module must not depend on framework API $target (${dep.configuration}); only $LOADER may"
                } else if (dep.configuration != "compileOnly") {
                    violations += "$module depends on framework API $target through ${dep.configuration}; it may only be compileOnly"
                }
            }
        }
        return violations
    }

    private val IMPORT = Regex("""^\s*import\s+(?:static\s+)?([\w.]+)""")

    fun importViolations(module: String, hostPrefixes: List<String>, file: String, source: String): List<String> {
        val violations = mutableListOf<String>()
        source.lines().forEachIndexed { index, line ->
            val name = IMPORT.find(line)?.groupValues?.get(1) ?: return@forEachIndexed
            val where = "$module $file:${index + 1}"
            if (name.startsWith(SERVICE_PACKAGE)) {
                if (module != APP) violations += "$where imports $name; only $APP may"
            } else if (module != LOADER && FRAMEWORK_PACKAGES.any { name.startsWith(it) }) {
                violations += "$where imports framework API $name; only $LOADER may"
            } else if (hostPrefixes.any { name.startsWith(it) }) {
                violations += "$where imports host class $name; reach it through a query"
            }
        }
        return violations
    }
}
