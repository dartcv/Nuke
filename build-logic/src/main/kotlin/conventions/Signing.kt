package conventions

import java.io.File

data class SigningInfo(val storeFile: File, val storePassword: String, val keyAlias: String, val keyPassword: String)

object SigningSource {
    val PROPERTY_KEYS: List<String> = listOf(
        "signing.storeFile", "signing.storePassword", "signing.keyAlias", "signing.keyPassword",
    )
    val ENV_KEYS: List<String> = listOf(
        "NUKE_SIGNING_STORE_FILE", "NUKE_SIGNING_STORE_PASSWORD", "NUKE_SIGNING_KEY_ALIAS", "NUKE_SIGNING_KEY_PASSWORD",
    )

    /**
     * Signing comes from local.properties when any of its four keys is set, otherwise from the environment.
     * The chosen source must have all four keys; blank values count as missing. Returns null when neither has any.
     */
    fun resolve(localProperties: Map<String, String>, env: Map<String, String>, rootDir: File): SigningInfo? =
        fromSource(localProperties, PROPERTY_KEYS, "local.properties", rootDir)
            ?: fromSource(env, ENV_KEYS, "the environment", rootDir)

    private fun fromSource(values: Map<String, String>, keys: List<String>, where: String, rootDir: File): SigningInfo? {
        val present = keys.associateWith { values[it]?.takeIf(String::isNotBlank) }
        if (present.values.all { it == null }) return null
        val missing = present.filterValues { it == null }.keys
        check(missing.isEmpty()) {
            "Incomplete signing configuration in $where: missing ${missing.joinToString()}. Set all of ${keys.joinToString()} or none."
        }
        val (store, storePassword, alias, keyPassword) = keys.map { present.getValue(it)!! }
        val storeFile = File(store).let { if (it.isAbsolute) it else rootDir.resolve(store) }
        return SigningInfo(storeFile, storePassword, alias, keyPassword)
    }
}
