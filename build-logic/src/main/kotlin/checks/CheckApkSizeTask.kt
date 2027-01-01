package checks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class CheckApkSizeTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val report: RegularFileProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val budgetFile: RegularFileProperty

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        val report = ApkSize.fromJson(report.get().asFile.readText())
        val violations = ApkSize.budgetViolations(report, ApkSize.parseBudget(budgetFile.get().asFile.readText()))
        if (violations.isNotEmpty()) {
            throw GradleException(
                "APK size budget exceeded for ${report.apk}:\n" + violations.joinToString("\n") { "  - $it" } +
                    "\nTo raise a budget, change size-budget.json in the same commit and give the reason in the commit message.",
            )
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
    }
}
