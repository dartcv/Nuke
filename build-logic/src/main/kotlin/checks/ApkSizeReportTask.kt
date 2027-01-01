package checks

import com.android.build.api.variant.BuiltArtifactsLoader
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class ApkSizeReportTask : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val apkFolder: DirectoryProperty

    @get:Internal abstract val artifactsLoader: Property<BuiltArtifactsLoader>

    @get:OutputFile abstract val jsonReport: RegularFileProperty
    @get:OutputFile abstract val markdownReport: RegularFileProperty

    @TaskAction
    fun report() {
        val apk = singleApk(artifactsLoader.get(), apkFolder)
        val report = ApkSize.measure(apk)
        jsonReport.get().asFile.apply { parentFile.mkdirs() }.writeText(ApkSize.toJson(report))
        markdownReport.get().asFile.apply { parentFile.mkdirs() }.writeText(ApkSize.toMarkdown(report))
        logger.lifecycle(ApkSize.toMarkdown(report))
    }
}

internal fun singleApk(loader: BuiltArtifactsLoader, folder: DirectoryProperty): File {
    val built = loader.load(folder.get()) ?: error("No APK metadata in ${folder.get().asFile}")
    val element = built.elements.singleOrNull() ?: error("Expected one APK in ${folder.get().asFile}, found ${built.elements.size}")
    return File(element.outputFile)
}
