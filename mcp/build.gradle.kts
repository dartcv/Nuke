plugins {
    id("nuke.jvm.library")
}

dependencies {
    api(project(":capability:api"))
    implementation(project(":core:runtime"))
    compileOnly(libs.json)
    testImplementation(libs.json)
}
