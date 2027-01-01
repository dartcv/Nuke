package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.runtime.loader.ModuleArtifact

/** What native/risk finds out about this device and this process (docs/11 section 8). Nothing of it is kept or sent. */
internal object DeviceCheck {
    // Both by how much they matter, the most first; the library writes them in lower case.
    private enum class Level { ALERT, WARN, INFO, UNKNOWN, OK }
    private enum class Kind { HARD, WEAK, ENV, NOTE }

    /** For the page only: it says how the device is protected, or not. */
    fun endpoint(artifact: ModuleArtifact) = "module.device.check" to Endpoint(false, Audience.UI_ONLY, "", "{}") { run(artifact) }

    /** Loads the library when it is first needed. */
    private fun run(artifact: ModuleArtifact): Map<String, Any?> {
        // Under Zygisk only the APK is there, and the linker can load from inside of it.
        if (artifact.nativeDir != null) System.load("${artifact.apkPath}!/lib/arm64-v8a/libnuke_risk.so") else System.loadLibrary("nuke_risk")
        return report(scan())
    }

    /** [text] has a check or a flag in every line, with tabs between the fields. */
    fun report(text: String?): Map<String, Any?> {
        val lines = text.orEmpty().lines().map { it.split('\t', limit = 4) }.filter { it.size == 4 && it[1].isNotEmpty() }
        val checks = lines.filter { it[0] == "check" }.map { it to (known<Level>(it[2]) ?: Level.UNKNOWN) }.sortedBy { it.second }
        val flags = lines.filter { it[0] == "flag" }.map { it to (known<Kind>(it[2]) ?: Kind.NOTE) }.sortedBy { it.second }
        check(checks.isNotEmpty()) { "The native checks returned nothing" }
        return mapOf(
            "verdict" to when {
                checks.any { it.second == Level.ALERT } || flags.any { it.first[3] == "1" } -> "ALERT"
                checks.any { it.second == Level.WARN } -> "CAUTION"
                checks.all { it.second == Level.UNKNOWN } -> "UNKNOWN"
                else -> "TRUSTED"
            },
            "checks" to checks.map { (it, level) -> mapOf("id" to it[1], "level" to level.name, "detail" to it[3]) },
            "flags" to flags.map { (it, kind) -> mapOf("name" to it[1], "kind" to kind.name, "tripped" to (it[3] == "1")) },
        )
    }

    private inline fun <reified T : Enum<T>> known(word: String): T? = enumValues<T>().firstOrNull { it.name.equals(word, ignoreCase = true) }

    private external fun scan(): String?
}
