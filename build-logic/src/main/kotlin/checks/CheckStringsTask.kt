package checks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class CheckStringsTask : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val i18nResDir: DirectoryProperty

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val foreignValuesFiles: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val requiredKeyFiles: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    @get:Internal abstract val rootDirectory: DirectoryProperty

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        val root = rootDirectory.get().asFile
        fun relative(file: File) = file.relativeTo(root).invariantSeparatorsPath

        val locales = i18nResDir.get().asFile.listFiles { f -> f.isDirectory && (f.name == "values" || f.name.startsWith("values-")) }
            .orEmpty()
            .associate { dir ->
                val parsed = dir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }.orEmpty().sortedBy { it.name }
                    .map { StringsXml.parse(it.readText(), relative(it)) }
                dir.name to ParsedValues(parsed.flatMap { it.strings }, parsed.flatMap { it.otherElements })
            }
        val violations = StringRules.checkLocales(locales).toMutableList()

        val required = requiredKeyFiles.files.flatMap { StringRules.parseRequiredKeys(it.readText()) }.toSet()
        val defaultKeys = locales["values"]?.strings.orEmpty().map { it.key }.toSet()
        violations += StringRules.checkRequired(defaultKeys, required)

        violations += StringRules.checkForeignResources(foreignValuesFiles.files.associate { relative(it) to it.readText() })

        for (file in sourceFiles.files.sortedBy { relative(it) }) {
            val language = SourceLanguage.of(file.name) ?: continue
            CjkLiterals.scan(file.readText(), language).forEach {
                violations += "${relative(file)}:${it.line}: CJK text outside comments: ${it.text}"
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException("String check failed:\n" + violations.joinToString("\n") { "  - $it" })
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
    }
}
