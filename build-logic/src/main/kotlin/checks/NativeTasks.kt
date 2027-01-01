package checks

import com.android.build.api.variant.BuiltArtifactsLoader
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import javax.inject.Inject

/** Runs a script of tools/. */
abstract class ToolTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val script: RegularFileProperty

    init {
        group = "build"
    }

    protected fun run(vararg arguments: String): String {
        val log = ByteArrayOutputStream()
        val name = script.get().asFile.name
        val result = try {
            exec.exec {
                commandLine(listOf("python3", script.get().asFile.path) + arguments)
                standardOutput = log
                errorOutput = log
                isIgnoreExitValue = true
            }
        } catch (e: Exception) {
            throw GradleException("Cannot run $name; is python3 installed?", e)
        }
        if (result.exitValue != 0) throw GradleException("$name failed:\n$log")
        return log.toString()
    }
}

/**
 * Builds libnuke_zygisk.so as the entry zygisk/arm64-v8a, once for debug and once with the signature check for release, and
 * the libraries that Kotlin loads: libnuke_risk.so and, for release only, libnuke_guard.so. libnuke_zygisk.so is no jniLib,
 * because only the installer reads it: this way the APK can compress it. AGP would drop a resource named .so.
 */
abstract class BuildNativeTask : ToolTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Inject abstract val files: FileSystemOperations

    @get:OutputDirectory abstract val debugDir: DirectoryProperty

    @get:OutputDirectory abstract val releaseDir: DirectoryProperty

    @get:OutputDirectory abstract val debugJniDir: DirectoryProperty

    @get:OutputDirectory abstract val releaseJniDir: DirectoryProperty

    @TaskAction
    fun build() {
        val out = temporaryDir
        run("--out", out.path)
        for ((name, target) in mapOf("debug" to debugDir, "release" to releaseDir, "debug-jni" to debugJniDir, "release-jni" to releaseJniDir)) {
            files.sync {
                from(out.resolve(name))
                into(target)
            }
        }
    }
}

/** Runs the signature check of native/guard on the release APK, and on damaged copies of it. */
abstract class CheckSignatureGuardTask : ToolTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkFolder: DirectoryProperty

    @get:Internal abstract val artifactsLoader: Property<BuiltArtifactsLoader>

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() = marker.get().asFile.writeOk(run("--check-apk", singleApk(artifactsLoader.get(), apkFolder).path))
}

/** Keeps the mapping of a release under its build id, which every log and diagnostic report names. */
abstract class ArchiveMappingTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val mapping: RegularFileProperty

    /** Holds assets/build-id. */
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildIdDir: DirectoryProperty

    @get:Internal abstract val archive: DirectoryProperty

    init {
        // Another task's build must not count as this one's.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun store() {
        val id = buildIdDir.get().asFile.walk().single { it.name == "build-id" }.readText().trim()
        val target = archive.get().asFile.apply { mkdirs() }.resolve("$id.txt.gz")
        mapping.get().asFile.inputStream().use { input -> GZIPOutputStream(target.outputStream()).use { input.copyTo(it) } }
        logger.lifecycle("Mapping: $target")
    }
}

/** Runs the tests and clippy of the Rust code. */
abstract class TestNativeTask : ToolTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun test() = marker.get().asFile.writeOk(run("--test"))
}

/** Installs the release APK as a Zygisk module into a temporary folder. */
abstract class CheckInstallerTask : ToolTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkFolder: DirectoryProperty

    @get:Internal abstract val artifactsLoader: Property<BuiltArtifactsLoader>

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() = marker.get().asFile.writeOk(run(singleApk(artifactsLoader.get(), apkFolder).path))
}

private fun File.writeOk(text: String) {
    parentFile.mkdirs()
    writeText(text)
}
