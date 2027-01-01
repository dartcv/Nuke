package checks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class CheckBoundariesTask : DefaultTask() {
    @get:Input abstract val modulePath: Property<String>

    /** Each entry is "configuration|notation". */
    @get:Input abstract val declaredDependencies: ListProperty<String>

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val hostPrefixesFile: RegularFileProperty

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val moduleDirectory: DirectoryProperty

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        val module = modulePath.get()
        val deps = declaredDependencies.get().map {
            DeclaredDependency(it.substringBefore('|'), it.substringAfter('|'))
        }
        val hostPrefixes = BoundaryRules.parseHostPrefixes(hostPrefixesFile.get().asFile.readText())
        val moduleDir = moduleDirectory.get().asFile

        val violations = BoundaryRules.dependencyViolations(module, deps).toMutableList()
        sources.files.sortedBy { it.path }.forEach { file ->
            val relative = file.relativeTo(moduleDir).invariantSeparatorsPath
            violations += BoundaryRules.importViolations(module, hostPrefixes, relative, file.readText())
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Module boundary violations in $module:\n" + violations.joinToString("\n") { "  - $it" })
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
    }
}
