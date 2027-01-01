package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.DebugQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.log.Log

/** Writes the password with which WeChat opens a database to the module's log, for looking at a database on a computer. */
@Feature(
    id = "other.database_credentials",
    category = Category.OTHER,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP, ProcessKind.OTHER],
)
@Requires(queries = [DebugQueries.OpenDatabase::class])
object DatabaseCredentials : FeatureEntry {
    override fun FeatureScope.install() {
        before(DebugQueries.OpenDatabase) {
            val name = args[0] as? String ?: "?"
            val password = (args[1] as? ByteArray)?.toString(Charsets.UTF_8).orEmpty()
            val cipher = args[2]
            Log.w("db_credentials name=$name password=$password cipher=${cipher?.let(::describe)}")
        }
    }

    /** The settings of the cipher that a computer needs to open the file; only what its class gives away. */
    private fun describe(cipher: Any): String = listOf("hmacAlgorithm", "hmacEnabled", "kdfAlgorithm", "kdfIteration", "pageSize").joinToString(",") { name ->
        val value = runCatching { cipher.javaClass.methods.firstOrNull { it.name == "get${name.replaceFirstChar(Char::uppercase)}" }?.invoke(cipher) }.getOrNull()
        "$name=$value"
    }
}
