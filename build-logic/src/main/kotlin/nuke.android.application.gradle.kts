import checks.ApkSizeReportTask
import checks.ArchiveMappingTask
import checks.BuildNativeTask
import checks.CheckApkContentsTask
import checks.CheckApkSizeTask
import checks.CheckInstallerTask
import checks.CheckSignatureGuardTask
import checks.GenerateBuildIdTask
import checks.GenerateEntryMetadataTask
import checks.TestNativeTask
import com.android.build.api.artifact.SingleArtifact
import conventions.applyKotlinCompilerFlags
import conventions.catalogLibrary
import conventions.catalogVersion
import conventions.registerBoundaryCheck

plugins {
    id("com.android.application")
}

val jvm = catalogVersion("jvm").toInt()

android {
    compileSdk = catalogVersion("compileSdk").toInt()
    defaultConfig {
        minSdk = catalogVersion("minSdk").toInt()
        targetSdk = catalogVersion("targetSdk").toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(jvm)
        targetCompatibility = JavaVersion.toVersion(jvm)
    }
}

kotlin {
    jvmToolchain(jvm)
}

applyKotlinCompilerFlags()

dependencies {
    testImplementation(catalogLibrary("junit"))
}

registerBoundaryCheck()

// libnuke_zygisk.so (docs/04 section 7.4). The script keeps its own caches in build/native of the root project.
val nativeSources = isolated.rootProject.projectDirectory.let { root ->
    root.dir("native").asFileTree.matching { exclude("**/target/**") } + files(root.file("app/host-scope.properties"))
}
val nativeScript = isolated.rootProject.projectDirectory.file("tools/build_native.py")
val buildNative = tasks.register<BuildNativeTask>("buildNative") {
    description = "Builds libnuke_zygisk.so, libnuke_guard.so and libnuke_risk.so with Rust, CMake and the NDK."
    script.set(nativeScript)
    sources.from(nativeSources)
}
val testNative = tasks.register<TestNativeTask>("testNative") {
    description = "Runs the tests and clippy of native/zygisk, native/guard and native/risk."
    script.set(nativeScript)
    sources.from(nativeSources)
    marker.set(layout.buildDirectory.file("checks/native.txt"))
}
tasks.named("check") { dependsOn(testNative) }

androidComponents {
    // Entry metadata, the xposedscope resource and HOST_SCOPE all come from app/host-scope.properties.
    onVariants { variant ->
        val generate = tasks.register<GenerateEntryMetadataTask>("generate${variant.name.replaceFirstChar { it.uppercase() }}EntryMetadata") {
            hostScopeFile.set(layout.projectDirectory.file("host-scope.properties"))
            versionName.set(providers.gradleProperty("nuke.versionName"))
            versionCode.set(providers.gradleProperty("nuke.versionCode"))
        }
        if (variant.buildType == "release") {
            variant.sources.resources?.addGeneratedSourceDirectory(buildNative, BuildNativeTask::releaseDir)
            variant.sources.jniLibs?.addGeneratedSourceDirectory(buildNative, BuildNativeTask::releaseJniDir)
        } else {
            variant.sources.resources?.addGeneratedSourceDirectory(buildNative, BuildNativeTask::debugDir)
            variant.sources.jniLibs?.addGeneratedSourceDirectory(buildNative, BuildNativeTask::debugJniDir)
        }
        // AGP names the folder after the task, so debug and release would share one: the last copy would end up in both APKs.
        buildNative.configure {
            debugDir.set(layout.buildDirectory.dir("generated/native/debug"))
            releaseDir.set(layout.buildDirectory.dir("generated/native/release"))
            debugJniDir.set(layout.buildDirectory.dir("generated/native/debug-jni"))
            releaseJniDir.set(layout.buildDirectory.dir("generated/native/release-jni"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(generate, GenerateEntryMetadataTask::assetsDir)
        variant.sources.resources?.addGeneratedSourceDirectory(generate, GenerateEntryMetadataTask::resourcesDir)
        variant.sources.res?.addGeneratedSourceDirectory(generate, GenerateEntryMetadataTask::resDir)
        variant.sources.kotlin?.addGeneratedSourceDirectory(generate, GenerateEntryMetadataTask::kotlinDir)

        // The build identity (docs/12 section 6): a hash of the sources, written to the dex and to assets/build-id.
        val root = isolated.rootProject.projectDirectory
        val buildId = tasks.register<GenerateBuildIdTask>("generate${variant.name.replaceFirstChar { it.uppercase() }}BuildId") {
            rootDirectory.set(root)
            sources.from(
                root.asFileTree.matching {
                    include("**/src/main/**", "**/build.gradle.kts", "gradle.properties", "gradle/libs.versions.toml")
                    include("core/host/host-prefixes.txt", "app/host-scope.properties", "native/**", "tools/build_native.py")
                    exclude("**/build/**", ".gradle/**", ".git/**", "**/node_modules/**", "native/*/target/**")
                },
            )
            versionName.set(providers.gradleProperty("nuke.versionName"))
            versionCode.set(providers.gradleProperty("nuke.versionCode"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(buildId, GenerateBuildIdTask::assetsDir)
        variant.sources.kotlin?.addGeneratedSourceDirectory(buildId, GenerateBuildIdTask::kotlinDir)

        if (variant.buildType == "release") {
            val archiveMapping = tasks.register<ArchiveMappingTask>("archiveMapping") {
                description = "Stores the release's R8 mapping by build id in mapping/."
                mapping.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
                buildIdDir.set(buildId.flatMap { it.assetsDir })
                archive.set(root.dir("mapping"))
            }
            tasks.matching { it.name == "assembleRelease" }.configureEach { dependsOn(archiveMapping) }
        }
    }

    // APK checks run on the release variant, the one that ships.
    onVariants(selector().withBuildType("release")) { variant ->
        val apkSizeReport = tasks.register<ApkSizeReportTask>("apkSizeReport") {
            group = "verification"
            description = "Writes the release APK's size by component to build/reports/apk-size.{json,md}."
            apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
            artifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            jsonReport.set(layout.buildDirectory.file("reports/apk-size.json"))
            markdownReport.set(layout.buildDirectory.file("reports/apk-size.md"))
        }
        val checkApkSize = tasks.register<CheckApkSizeTask>("checkApkSize") {
            group = "verification"
            description = "Checks the release APK's size against size-budget.json."
            report.set(apkSizeReport.flatMap { it.jsonReport })
            budgetFile.set(isolated.rootProject.projectDirectory.file("size-budget.json"))
            marker.set(layout.buildDirectory.file("checks/apk-size.ok"))
        }
        val checkApkContents = tasks.register<CheckApkContentsTask>("checkApkContents") {
            group = "verification"
            description = "Checks the release APK for banned classes, leftover entries and the loader entry metadata."
            apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
            artifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            hostPrefixesFile.set(isolated.rootProject.projectDirectory.file("core/host/host-prefixes.txt"))
            hostScopeFile.set(layout.projectDirectory.file("host-scope.properties"))
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            marker.set(layout.buildDirectory.file("checks/apk-contents.ok"))
        }
        val checkInstaller = tasks.register<CheckInstallerTask>("checkInstaller") {
            group = "verification"
            description = "Runs the installer of the Zygisk module in a temporary folder."
            script.set(isolated.rootProject.projectDirectory.file("tools/check_zygisk_installer.py"))
            apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
            artifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            marker.set(layout.buildDirectory.file("checks/installer.txt"))
        }
        val checkSignatureGuard = tasks.register<CheckSignatureGuardTask>("checkSignatureGuard") {
            group = "verification"
            description = "Checks that the release APK passes its own signature check, and that damaged copies do not."
            script.set(nativeScript)
            sources.from(nativeSources)
            apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
            artifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            marker.set(layout.buildDirectory.file("checks/signature-guard.txt"))
        }
        tasks.named("check") { dependsOn(checkApkSize, checkApkContents, checkInstaller, checkSignatureGuard) }
        // An APK signed with another key would never run.
        tasks.matching { it.name == "assembleRelease" }.configureEach { dependsOn(checkSignatureGuard) }
    }
}
