package me.dartcv.nuke.i18n

import android.content.res.Resources

/**
 * The module's strings (docs/03): set once module resources are open, never read from the host's resources.
 * Reading before [install] is a programming error.
 */
object Strings {
    @Volatile
    private var resources: Resources? = null

    fun install(resources: Resources) {
        this.resources = resources
    }

    val isReady: Boolean get() = resources != null

    fun get(id: Int, vararg args: Any): String {
        val res = checkNotNull(resources) { "Strings read before module resources were installed" }
        return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
    }

    /** Looks a string up by key, for keys derived from ids; checkStrings guarantees that those exist. */
    fun byName(key: String, vararg args: Any): String {
        val id = StringTable.id(key)
        require(id != 0) { "Unknown string key: $key" }
        return get(id, *args)
    }
}
