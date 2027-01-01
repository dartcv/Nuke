package checks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Generates StringTable from the default locale's string keys. */
abstract class GenerateStringTableTask : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val valuesDir: DirectoryProperty

    @get:OutputDirectory abstract val kotlinDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = kotlinDir.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        dir.resolve("me/dartcv/nuke/i18n/StringTable.kt").apply {
            parentFile.mkdirs()
            writeText(StringTableSource.kotlin(stringKeys(valuesDir.get().asFile)))
        }
    }
}

/** The string keys of every XML file in [valuesDir]. */
internal fun stringKeys(valuesDir: File): List<String> =
    valuesDir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }.orEmpty().sortedBy { it.name }
        .flatMap { StringsXml.parse(it.readText(), it.name).strings }.map { it.key }
