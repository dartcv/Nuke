package checks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Generates entry metadata, the xposedscope resource and HOST_SCOPE from app/host-scope.properties. */
abstract class GenerateEntryMetadataTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val hostScopeFile: RegularFileProperty

    @get:OutputDirectory abstract val assetsDir: DirectoryProperty
    @get:OutputDirectory abstract val resourcesDir: DirectoryProperty
    @get:Input abstract val versionName: Property<String>
    @get:Input abstract val versionCode: Property<String>
    @get:OutputDirectory abstract val resDir: DirectoryProperty
    @get:OutputDirectory abstract val kotlinDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val scope = EntryMetadata.parseHostScope(hostScopeFile.get().asFile.readText())
        val assets = fresh(assetsDir)
        val resources = fresh(resourcesDir)
        for ((path, content) in EntryMetadata.apkFiles(scope)) {
            val file = if (path.startsWith(ASSETS)) assets.resolve(path.removePrefix(ASSETS)) else resources.resolve(path)
            write(file, content)
        }
        write(resources.resolve("module.prop"), EntryMetadata.moduleProp(versionName.get(), versionCode.get()))
        write(fresh(resDir).resolve("values/xposed_scope.xml"), EntryMetadata.scopeResourceXml(scope))
        write(fresh(kotlinDir).resolve("me/dartcv/nuke/assembly/GeneratedHostScope.kt"), EntryMetadata.hostScopeKotlin(scope))
    }

    private fun fresh(dir: DirectoryProperty): File =
        dir.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }

    private fun write(file: File, content: String) {
        file.parentFile.mkdirs()
        file.writeText(content)
    }

    private companion object {
        const val ASSETS = "assets/"
    }
}
