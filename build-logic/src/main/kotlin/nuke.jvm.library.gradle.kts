import conventions.applyKotlinCompilerFlags
import conventions.catalogLibrary
import conventions.catalogVersion
import conventions.registerBoundaryCheck

plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
}

kotlin {
    jvmToolchain(catalogVersion("jvm").toInt())
}

applyKotlinCompilerFlags()

dependencies {
    testImplementation(catalogLibrary("junit"))
}

registerBoundaryCheck()
