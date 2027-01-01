package me.dartcv.nuke.host.storage

import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger

class ConfigFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** config.json: {"version":1,"generation":N,"global":{...},"features":{"<id>":{"enabled":b,"options":{...}}}}; "enabled" may be missing. */
object ConfigCodec {
    private const val VERSION = 1

    fun encode(config: ModuleConfig): String {
        val features = JSONObject()
        for ((id, settings) in config.features) {
            val entry = JSONObject().put("options", JsonValues.toJson(settings.options))
            settings.enabled?.let { entry.put("enabled", it) }
            features.put(id, entry)
        }
        return JSONObject()
            .put("version", VERSION)
            .put("generation", config.generation)
            .put("global", JsonValues.toJson(config.global))
            .put("features", features)
            .toString()
    }

    fun decode(text: String): ModuleConfig {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw ConfigFormatException("config is not a JSON object", e)
        }
        val version = root.opt("version")
        if (version !is Number || version.toInt() != VERSION) throw ConfigFormatException("unsupported config version: $version")
        val generation = root.opt("generation") as? Number ?: throw ConfigFormatException("config has no generation")
        val global = root.optJSONObject("global")?.let(JsonValues::fromJson) ?: emptyMap()
        val features = mutableMapOf<String, FeatureSettings>()
        root.optJSONObject("features")?.let { all ->
            for (id in all.keys()) {
                val entry = all.optJSONObject(id) ?: throw ConfigFormatException("features.$id is not an object")
                val enabled = entry.opt("enabled")
                if (enabled != null && enabled !is Boolean) throw ConfigFormatException("features.$id.enabled is not a boolean")
                features[id] = FeatureSettings(enabled, entry.optJSONObject("options")?.let(JsonValues::fromJson) ?: emptyMap())
            }
        }
        return ModuleConfig(generation.toLong(), global, features)
    }
}

/** Plain Kotlin values to and from org.json; integers become Long and other numbers Double. */
internal object JsonValues {
    fun toJson(map: Map<String, Any?>): JSONObject = JSONObject().also { obj -> map.forEach { (k, v) -> obj.put(k, wrap(v)) } }

    fun fromJson(obj: JSONObject): Map<String, Any?> = obj.keys().asSequence().associateWith { unwrap(obj.opt(it)) }

    private fun wrap(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().also { obj -> value.forEach { (k, v) -> obj.put(k as String, wrap(v)) } }
        is List<*> -> JSONArray().also { arr -> value.forEach { arr.put(wrap(it)) } }
        is String, is Boolean, is Long, is Double -> value
        is Int -> value.toLong()
        is Float -> value.toDouble()
        else -> throw IllegalArgumentException("Not a JSON value: ${value.javaClass.name}")
    }

    private fun unwrap(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> fromJson(value)
        is JSONArray -> (0 until value.length()).map { unwrap(value.opt(it)) }
        is Int, is Long, is Short, is Byte, is BigInteger -> (value as Number).toLong()
        is BigDecimal -> if (value.scale() <= 0) value.toLong() else value.toDouble()
        is Number -> value.toDouble()
        else -> value
    }
}
