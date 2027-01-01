plugins {
    id("nuke.jvm.library")
    id("nuke.ksp")
}

dependencies {
    api(project(":core:runtime"))
    // The device provides org.json; it must never reach the APK.
    compileOnly(libs.json)
    testImplementation(libs.json)
}
