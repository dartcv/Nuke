plugins {
    id("nuke.android.library")
    id("nuke.ksp")
}

android {
    namespace = "me.dartcv.nuke.feature"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":feature:api"))
    // android.jar's org.json is an empty stub in unit tests.
    testImplementation(libs.json)
}
