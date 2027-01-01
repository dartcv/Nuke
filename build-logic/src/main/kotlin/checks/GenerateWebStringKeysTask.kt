package checks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Generates keys.gen.ts for the web UI from the default locale's string keys. */
abstract class GenerateWebStringKeysTask : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val valuesDir: DirectoryProperty

    @get:OutputFile abstract val keysFile: RegularFileProperty

    @TaskAction
    fun generate() {
        keysFile.get().asFile.apply { parentFile.mkdirs() }
            .writeText(WebStringKeysSource.typescript(stringKeys(valuesDir.get().asFile)))
    }
}
