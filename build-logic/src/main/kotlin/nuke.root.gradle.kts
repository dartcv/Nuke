import checks.CheckStringsTask

plugins {
    base
}

tasks.named("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

val scanExcludes = listOf("i18n/**", "build-logic/**", "**/build/**", "**/node_modules/**", ".gradle/**", ".git/**")

val checkStrings = tasks.register<CheckStringsTask>("checkStrings") {
    group = "verification"
    description = "Checks i18n string resources and CJK text in sources against docs/03."
    i18nResDir.set(layout.projectDirectory.dir("i18n/src/main/res"))
    foreignValuesFiles.from(fileTree(layout.projectDirectory) {
        include("**/src/*/res/values*/*.xml")
        exclude(scanExcludes)
    })
    // The keys derived from feature declarations, written by :app's KSP run (docs/03 section 4).
    requiredKeyFiles.from(layout.projectDirectory.file("app/build/generated/ksp/debug/resources/required-strings.txt"))
    dependsOn(":app:kspDebugKotlin")
    sourceFiles.from(fileTree(layout.projectDirectory) {
        include("**/src/main/**/*.kt", "**/src/main/**/*.java", "ui/web/src/**/*.ts", "ui/web/src/**/*.tsx")
        exclude(scanExcludes)
        exclude("ui/web/src/i18n/keys.gen.ts") // generated
    })
    rootDirectory.set(layout.projectDirectory)
    marker.set(layout.buildDirectory.file("checks/strings.ok"))
}

tasks.named("check") {
    dependsOn(checkStrings)
}
