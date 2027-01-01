import checks.GenerateStringTableTask
import checks.GenerateWebStringKeysTask

plugins {
    id("nuke.android.library")
}

android {
    namespace = "me.dartcv.nuke.i18n"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

androidComponents {
    onVariants { variant ->
        val table = tasks.register<GenerateStringTableTask>("generate${variant.name.replaceFirstChar { it.uppercase() }}StringTable") {
            valuesDir.set(layout.projectDirectory.dir("src/main/res/values"))
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(table, GenerateStringTableTask::kotlinDir)
    }
}

val generateWebStringKeys = tasks.register<GenerateWebStringKeysTask>("generateWebStringKeys") {
    group = "build"
    description = "Generates ui/web/src/i18n/keys.gen.ts, the union of all string keys."
    valuesDir.set(layout.projectDirectory.dir("src/main/res/values"))
    keysFile.set(isolated.rootProject.projectDirectory.file("ui/web/src/i18n/keys.gen.ts"))
}

tasks.named("preBuild") {
    dependsOn(generateWebStringKeys)
}
