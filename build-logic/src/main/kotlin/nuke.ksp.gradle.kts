plugins {
    id("com.google.devtools.ksp")
}

dependencies {
    "ksp"(project(":ksp"))
}

ksp {
    arg("nuke.module", path.removePrefix(":").replace(':', '.'))
    // Only the application module sees every index, so it alone builds the catalog (docs/02 section 4).
    arg("nuke.mode", if (path == ":app") "aggregate" else "module")
}
