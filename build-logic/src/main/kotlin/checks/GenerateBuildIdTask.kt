package checks

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Writes assets/build-id and BUILD_ID from a hash of [sources], relative to [rootDirectory]. */
abstract class GenerateBuildIdTask : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val rootDirectory: DirectoryProperty
    @get:Input abstract val versionName: Property<String>
    @get:Input abstract val versionCode: Property<String>
    @get:OutputDirectory abstract val assetsDir: DirectoryProperty
    @get:OutputDirectory abstract val kotlinDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val root = rootDirectory.get().asFile
        val files = sources.files.filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes() }
        val id = BuildId.compute(versionName.get(), versionCode.get(), files)
        write(assetsDir, "build-id", "$id\n")
        write(kotlinDir, "me/dartcv/nuke/assembly/GeneratedBuildId.kt", BuildId.kotlin(id))
    }

    private fun write(dir: DirectoryProperty, path: String, content: String) {
        val base = dir.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        base.resolve(path).apply {
            parentFile.mkdirs()
            writeText(content)
        }
    }
}
