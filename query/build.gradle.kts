plugins {
    id("nuke.android.library")
    id("nuke.ksp")
}

android {
    namespace = "me.dartcv.nuke.query"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core:runtime"))
    // Its matcher DSL is part of the query types.
    api(libs.dexkit)
    implementation(project(":core:host"))
    // android.jar's org.json is an empty stub in unit tests; the device provides the real one.
    testImplementation(libs.json)
}
