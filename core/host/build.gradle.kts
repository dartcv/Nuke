plugins {
    id("nuke.android.library")
}

android {
    namespace = "me.dartcv.nuke.host"
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core:runtime"))
    implementation(project(":i18n"))
    // android.jar's org.json is an empty stub in unit tests; the device provides the real one.
    testImplementation(libs.json)
}

tasks.withType<Test>().configureEach {
    // SubclassDexTest lets Android's own reader look at what it wrote.
    val sdk = androidComponents.sdkComponents.sdkDirectory
    jvmArgumentProviders.add {
        listOf("-Dnuke.dexdump=" + sdk.get().asFile.resolve("build-tools").listFiles().orEmpty().sorted().lastOrNull()?.resolve("dexdump"))
    }
}
