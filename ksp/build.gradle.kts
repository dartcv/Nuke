// Build time only: the KSP processor that generates feature descriptors, module indexes and the app catalog
// (docs/02 section 4). It never reaches an APK.
plugins {
    id("nuke.jvm.library")
}

dependencies {
    implementation(libs.ksp.api)
    // Fixture tests run the real KSP2 analysis in process (docs/13 section 7).
    testImplementation(libs.json)
    testImplementation(libs.ksp.aa)
    testImplementation(libs.ksp.commonDeps)
    testImplementation(project(":core:runtime"))
    testImplementation(project(":capability:api"))
}
