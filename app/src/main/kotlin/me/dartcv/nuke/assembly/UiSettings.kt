package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.config.UiLanguage
import me.dartcv.nuke.runtime.config.UiTheme
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the user sets for the settings page itself: the ui.* values of [config] and the [background] picture, which is kept
 * as a data URL. WeChat and the module's own app each have their own. [settle] waits until listeners of the config ran.
 */
internal class UiSettings(private val config: ConfigStore, private val background: File, private val settle: () -> Unit) {
    /** [parse] gives the value to store, or throws when it is none. */
    private class Setting(val name: String, val key: String, val schema: String, val default: Any?, val parse: (Any?) -> Any?)

    private val picture = AtomicFile(background)

    val endpoints: Map<String, Endpoint> = mapOf(
        "module.settings.get" to Endpoint(false, Audience.ADMIN, "Returns the module's settings.", NOTHING) { read() },
        "module.settings.set" to Endpoint(true, Audience.ADMIN, "Changes the module's settings.", SCHEMA, ::write),
        // A picture is large and nobody else's business.
        "module.background.get" to Endpoint(false, Audience.UI_ONLY, "", NOTHING) { mapOf("data" to picture.read()) },
        "module.background.set" to Endpoint(true, Audience.UI_ONLY, "", NOTHING) { input ->
            require(input.has("data")) { "data is missing" }
            if (input.isNull("data")) clear() else input.required<String>("data").let { data ->
                require(isPicture(data)) { "data must be a PNG or JPEG picture of at most 8 MiB as a data URL" }
                picture.update { data }
            }
            emptyMap()
        },
    )

    /** Deletes the picture; the rest goes with the config. */
    fun clear() {
        background.delete()
    }

    private fun read(): Map<String, Any?> {
        val stored = config.current.global
        return SETTINGS.associate { it.name to it.read(stored) } + ("hasBackground" to background.isFile)
    }

    private fun write(input: JSONObject): Map<String, Any?> {
        val changes = SETTINGS.filter { input.has(it.name) }.associate { it.key to it.accept(it.name, plain(input.opt(it.name))) }
        if (changes.isNotEmpty()) {
            config.update { it.copy(global = it.global + changes) }
            settle()
        }
        return read()
    }

    companion object {
        const val WELCOMED_KEY = "ui.welcomed"
        private const val NOTHING = """{"type":"object","additionalProperties":false}"""
        private const val MAX_PICTURE = 8 shl 20
        private const val MAX_RECENT = 12
        private const val BOOLEAN = """{"type":"boolean"}"""
        private val PICTURE = Regex("data:image/(png|jpeg);base64,")

        private val SETTINGS = listOf(
            choice("language", ModuleConfig.LANGUAGE_KEY, UiLanguage.entries.map { it.key }, UiLanguage.SYSTEM.key),
            switch("developerMode", "ui.developer_mode"),
            switch("haptics", "ui.haptics"),
            choice("theme", ModuleConfig.THEME_KEY, UiTheme.entries.map { it.key }, UiTheme.SYSTEM.key),
            Setting("accent", "ui.accent", """{"type":["string","null"],"description":"#RRGGBB, or null for the default"}""", null) { it?.let(::colour) },
            Setting("recentAccents", "ui.recent_accents", """{"type":"array","items":{"type":"string"}}""", emptyList<String>()) { value ->
                requireNotNull(value as? List<*>) { "must be a list" }.map(::colour).distinct().take(MAX_RECENT)
            },
            number("backgroundBlur", "ui.background_blur", 0..40, 0),
            number("backgroundDim", "ui.background_dim", 0..100, 0),
            number("cardOpacity", "ui.card_opacity", 20..100, 100),
            switch("cardBlur", "ui.card_blur"),
            switch("welcomed", WELCOMED_KEY),
        )
        private val SCHEMA =
            """{"type":"object","properties":{${SETTINGS.joinToString(",") { "\"${it.name}\":${it.schema}" }}},"required":[],"additionalProperties":false}"""

        /** Throws when one of the ui.* values in [global] is wrong. Those that this version does not know are left alone. */
        fun check(global: Map<String, Any?>) {
            for (setting in SETTINGS) if (setting.key in global) setting.accept(setting.key, global[setting.key])
        }

        private fun Setting.accept(label: String, value: Any?): Any? = try {
            parse(value)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("$label: ${e.message}", e)
        }

        private fun Setting.read(stored: Map<String, Any?>): Any? = try {
            if (key in stored) parse(stored[key]) else default
        } catch (_: IllegalArgumentException) {
            default
        }

        private fun switch(name: String, key: String) =
            Setting(name, key, BOOLEAN, false) { requireNotNull(it as? Boolean) { "must be a boolean" } }

        private fun choice(name: String, key: String, values: List<String>, default: String) =
            Setting(name, key, JSONObject().put("type", "string").put("enum", JSONArray(values)).toString(), default) { value ->
                requireNotNull(values.firstOrNull { it == value }) { "must be one of $values" }
            }

        private fun number(name: String, key: String, range: IntRange, default: Int) =
            Setting(name, key, """{"type":"integer","minimum":${range.first},"maximum":${range.last}}""", default) { value ->
                val number = (value as? Int)?.toLong() ?: value as? Long
                requireNotNull(number?.takeIf { it in range }) { "must be a whole number from ${range.first} to ${range.last}" }
            }

        private fun colour(value: Any?): String {
            val digits = (value as? String)?.trim()?.removePrefix("#").orEmpty()
            require(digits.length == 6 && digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) { "must be a colour like #EC4899" }
            return "#" + digits.uppercase()
        }

        /** The page puts it into a style, so nothing but Base64 may follow the prefix. */
        private fun isPicture(data: String): Boolean {
            val start = PICTURE.matchAt(data, 0)?.value?.length ?: return false
            return data.length in start + 1..MAX_PICTURE &&
                (start until data.length).all { data[it].let { c -> c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '+' || c == '/' || c == '=' } }
        }
    }
}
