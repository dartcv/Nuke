import conventions.applyKotlinCompilerFlags
import conventions.catalogLibrary
import conventions.catalogVersion
import conventions.registerBoundaryCheck

plugins {
    id("com.android.library")
}

val jvm = catalogVersion("jvm").toInt()

android {
    compileSdk = catalogVersion("compileSdk").toInt()
    defaultConfig {
        minSdk = catalogVersion("minSdk").toInt()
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
