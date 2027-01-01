package conventions

import checks.BoundaryRules
import checks.CheckBoundariesTask
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.kotlin.dsl.register

/** Registers checkBoundaries for this module and makes check depend on it. */
fun Project.registerBoundaryCheck() {
    val modulePath = path
    val configurations = configurations
    val task = tasks.register<CheckBoundariesTask>("checkBoundaries") {
        group = "verification"
        description = "Checks this module's dependencies and imports against docs/02 §2."
        this.modulePath.set(modulePath)
        declaredDependencies.set(provider {
            BoundaryRules.CHECKED_CONFIGURATIONS.sorted().flatMap { name ->
                configurations.findByName(name)?.dependencies.orEmpty().map { dependency ->
                    val notation = if (dependency is ProjectDependency) dependency.path else "${dependency.group}:${dependency.name}"
                    "$name|$notation"
                }
            }
        })
        hostPrefixesFile.set(isolated.rootProject.projectDirectory.file("core/host/host-prefixes.txt"))
        sources.from(layout.projectDirectory.dir("src/main").asFileTree.matching { include("**/*.kt", "**/*.java") })
        moduleDirectory.set(layout.projectDirectory)
        marker.set(layout.buildDirectory.file("checks/boundaries.ok"))
    }
    tasks.named("check") { dependsOn(task) }
}
