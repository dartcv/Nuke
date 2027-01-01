package checks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/**
 * Runs npm in [directory]. [output] is a file the command writes; when it writes none, as a test run, the task keeps
 * the command's text there.
 */
abstract class NpmTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations

    @get:Internal abstract val directory: DirectoryProperty

    @get:Input abstract val arguments: ListProperty<String>

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile abstract val output: RegularFileProperty

    init {
        group = "build"
    }

    @TaskAction
    fun run() {
        val file = output.get().asFile
        file.delete()
        val log = ByteArrayOutputStream()
        val npm = if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm"
        val result = try {
            exec.exec {
                workingDir(directory)
                commandLine(listOf(npm) + arguments.get())
                standardOutput = log
                errorOutput = log
                isIgnoreExitValue = true
            }
        } catch (e: Exception) {
            throw GradleException("Cannot run npm. Install Node LTS, or build with -Pnuke.webui.skip=true.", e)
        }
        if (result.exitValue != 0) {
            throw GradleException("npm ${arguments.get().joinToString(" ")} failed (exit ${result.exitValue}):\n$log")
        }
        if (!file.exists()) {
            file.parentFile.mkdirs()
            file.writeText(log.toString())
        }
    }
}
