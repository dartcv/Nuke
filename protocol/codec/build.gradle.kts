plugins {
    id("nuke.jvm.library")
}

dependencies {
    compileOnly(libs.json)
    testImplementation(libs.json)
}
