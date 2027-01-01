import conventions.SigningSource
import java.util.Properties

plugins {
    id("nuke.android.application")
    id("nuke.ksp")
}

// Read through providers so the configuration cache sees changes to either source.
val rootDirectory = isolated.rootProject.projectDirectory
val localProperties: Map<String, String> =
    providers.fileContents(rootDirectory.file("local.properties")).asText.orNull
        ?.let { text -> Properties().apply { load(text.reader()) } }
        ?.let { p -> p.stringPropertyNames().associateWith { p.getProperty(it) } }
        .orEmpty()
val signing = SigningSource.resolve(
    localProperties,
    providers.environmentVariablesPrefixedBy("NUKE_SIGNING_").get(),
    rootDirectory.asFile,
)

android {
    namespace = "me.dartcv.nuke"

    defaultConfig {
        applicationId = "me.dartcv.nuke"
        versionCode = providers.gradleProperty("nuke.versionCode").get().toInt()
        versionName = providers.gradleProperty("nuke.versionName").get()
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        localeFilters += listOf("zh", "b+zh+Hant")
        additionalParameters += listOf("--allow-reserved-package-id", "--package-id", "0x79")
    }

    lint {
        // Notifications are posted in WeChat's process, and WeChat has the permission for them.
        disable += "NotificationPermission"
    }

    if (signing != null) {
        require(signing.storeFile.isFile) { "Signing store file not found: ${signing.storeFile}" }
        signingConfigs.create("release") {
            storeFile = signing.storeFile
            storePassword = signing.storePassword
            keyAlias = signing.keyAlias
            keyPassword = signing.keyPassword
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signing != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Debug and release share the key, so either can be installed over the other.
            if (signing != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/*.version",
                "META-INF/**/*.kotlin_module",
                "kotlin/**",
                "DebugProbesKt.bin",
                "**/*.kotlin_builtins",
                // Build reports of the KSP aggregation (docs/02 section 4).
                "/catalog.json",
                "/required-strings.txt",
            )
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// A release runs only when the project's own key signed it (docs/04 section 9), so without a key there is none to build.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = signing != null }
}
if (signing == null) logger.lifecycle("No signing key is configured: only the debug APK can be built")

dependencies {
    implementation(project(":core:runtime"))
    implementation(project(":core:loader"))
    implementation(project(":core:host"))
    implementation(project(":i18n"))
    implementation(project(":query"))
    implementation(project(":capability:api"))
    implementation(project(":capability:runtime"))
    implementation(project(":capability:impl"))
    implementation(project(":feature:api"))
    implementation(project(":feature"))
    implementation(project(":mcp"))
    implementation(project(":ui"))
    implementation(libs.libxposed.service)
    // For R8 only, which takes an object of a class it cannot see for null and drops the calls on it.
    compileOnly(libs.xposed.api)
    compileOnly(libs.libxposed.api)
    // android.jar's org.json is an empty stub in unit tests; the device provides the real one.
    testImplementation(libs.json)
}
