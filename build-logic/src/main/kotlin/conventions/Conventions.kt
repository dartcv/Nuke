package conventions

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

private fun Project.catalog() = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun Project.catalogVersion(alias: String): String =
    catalog().findVersion(alias).orElseThrow { IllegalStateException("No version '$alias' in libs.versions.toml") }.requiredVersion

fun Project.catalogLibrary(alias: String): Provider<MinimalExternalModuleDependency> =
    catalog().findLibrary(alias).orElseThrow { IllegalStateException("No library '$alias' in libs.versions.toml") }

val KOTLIN_COMPILER_FLAGS: List<String> = listOf(
    "-Xno-param-assertions",
    "-Xno-call-assertions",
    "-Xno-receiver-assertions",
)

fun Project.applyKotlinCompilerFlags() {
    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions.freeCompilerArgs.addAll(KOTLIN_COMPILER_FLAGS)
    }
}
