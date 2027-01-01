plugins {
    id("nuke.android.library")
    id("nuke.ksp")
}

android {
    namespace = "me.dartcv.nuke.capability.impl"
}

dependencies {
    implementation(project(":capability:api"))
    implementation(project(":core:runtime"))
    implementation(project(":core:host"))
    implementation(project(":query"))
    implementation(project(":protocol:codec"))
    implementation(project(":protocol:transport"))
    testImplementation(libs.json)
}
