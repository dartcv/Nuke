plugins {
    id("nuke.android.library")
}

android {
    namespace = "me.dartcv.nuke.loader"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core:runtime"))
    compileOnly(libs.xposed.api)
    compileOnly(libs.libxposed.api)
    testImplementation(libs.xposed.api)
    testImplementation(libs.libxposed.api)
}
