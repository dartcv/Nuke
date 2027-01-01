pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://api.xposed.info/") {
            content { includeGroup("de.robv.android.xposed") }
        }
    }
}

rootProject.name = "Nuke"

include(
    ":core:runtime",
    ":core:loader",
    ":core:host",
    ":i18n",
    ":query",
    ":protocol:codec",
    ":protocol:transport",
    ":capability:api",
    ":capability:runtime",
    ":capability:impl",
    ":feature:api",
    ":feature",
    ":mcp",
    ":ui",
    ":ksp",
    ":app",
)
