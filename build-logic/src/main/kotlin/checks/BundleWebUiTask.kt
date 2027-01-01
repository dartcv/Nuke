package checks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Puts the settings page into the assets as webui/index.html (docs/10 section 4). */
abstract class BundleWebUiTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val page: RegularFileProperty

    @get:OutputDirectory abstract val assetsDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val target = assetsDir.get().file("webui/index.html").asFile
        target.parentFile.mkdirs()
        page.get().asFile.copyTo(target, overwrite = true)
    }
}
