import checks.BundleWebUiTask
import checks.NpmTask

plugins {
    id("nuke.android.library")
    id("nuke.ksp")
}

android {
    namespace = "me.dartcv.nuke.ui"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

val webDir = layout.projectDirectory.dir("web")
val skipWebUi = providers.gradleProperty("nuke.webui.skip").map(String::toBoolean).getOrElse(false)

val webInstall = tasks.register<NpmTask>("webInstall") {
    description = "Installs the web page's npm packages as locked."
    directory.set(webDir)
    arguments.set(listOf("ci", "--no-audit", "--no-fund"))
    sources.from(webDir.file("package.json"), webDir.file("package-lock.json"))
    output.set(webDir.file("node_modules/.package-lock.json"))
}

fun NpmTask.usesSources() {
    dependsOn(webInstall)
    directory.set(webDir)
    dependsOn(":i18n:generateWebStringKeys")
    sources.from(
        fileTree(webDir.dir("src")), webDir.file("index.html"), webDir.file("package.json"), webDir.file("package-lock.json"),
        webDir.file("tsconfig.json"), webDir.file("vite.config.ts"),
    )
}

val webBuild = tasks.register<NpmTask>("webBuild") {
    description = "Type-checks and bundles the web page into web/dist/index.html."
    usesSources()
    arguments.set(listOf("run", "build"))
    output.set(webDir.file("dist/index.html"))
}

val webTest = tasks.register<NpmTask>("webTest") {
    description = "Runs the web page's unit tests."
    usesSources()
    // licenses.test.ts compares the page's list with them.
    sources.from(
        rootProject.file("gradle/libs.versions.toml"), rootProject.file("native/third_party.lock.json"), rootProject.file("native/zygisk/Cargo.lock"),
    )
    arguments.set(listOf("test"))
    output.set(layout.buildDirectory.file("reports/web-test.txt"))
}

if (!skipWebUi) tasks.named("check") { dependsOn(webTest) }

androidComponents {
    onVariants { variant ->
        val bundle = tasks.register<BundleWebUiTask>("bundle${variant.name.replaceFirstChar { it.uppercase() }}WebUi") {
            if (skipWebUi) page.set(layout.projectDirectory.file("src/main/webui-placeholder/index.html"))
            else page.set(webBuild.flatMap { it.output })
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleWebUiTask::assetsDir)
    }
}

dependencies {
    implementation(project(":feature:api"))
    // android.jar's org.json is an empty stub in unit tests; the device provides the real one.
    testImplementation(libs.json)
}
