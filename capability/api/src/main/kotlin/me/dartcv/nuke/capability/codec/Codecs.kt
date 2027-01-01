package me.dartcv.nuke.capability.codec

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.Base64

/** The codecs that generated ones are built from. They convert nothing: a number is never read from a string. */
object Codecs {
    val BOOLEAN: Codec<Boolean> = simple { json, path -> json as? Boolean ?: throw DecodeException(path, "expected a boolean") }
    val STRING: Codec<String> = simple { json, path -> json as? String ?: throw DecodeException(path, "expected a string") }
    val INT: Codec<Int> = simple { json, path ->
        whole(json)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt() ?: throw DecodeException(path, "expected a 32-bit integer")
    }
    val LONG: Codec<Long> = simple { json, path -> whole(json) ?: throw DecodeException(path, "expected a 64-bit integer") }
    val DOUBLE: Codec<Double> = object : Codec<Double> {
        override fun encode(value: Double): Any = value.also { require(it.isFinite()) { "JSON has no number $it" } }

        override fun decode(json: Any?, path: String): Double =
            (json as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: throw DecodeException(path, "expected a number")
    }

    val BYTES: Codec<ByteArray> = object : Codec<ByteArray> {
        override fun encode(value: ByteArray): Any = Base64.getEncoder().encodeToString(value)

        override fun decode(json: Any?, path: String): ByteArray = try {
            Base64.getDecoder().decode(STRING.decode(json, path))
        } catch (_: IllegalArgumentException) {
            throw DecodeException(path, "expected base64")
        }
    }

    /** JSON without a fixed form. */
    val OBJECT: Codec<JSONObject> = simple { json, path -> json as? JSONObject ?: throw DecodeException(path, "expected an object") }

    /** The response of a capability that returns nothing: {}. */
    val UNIT: Codec<Unit> = object : Codec<Unit> {
        override fun encode(value: Unit): Any = JSONObject()

        override fun decode(json: Any?, path: String) {
            ObjectReader(json, path, emptySet())
        }
    }

    /** The tag of a variant. */
    fun constant(text: String): Codec<String> = checked(STRING, "must be \"$text\"") { it == text }

    fun <E : Enum<E>> enum(values: List<E>): Codec<E> = object : Codec<E> {
        override fun encode(value: E): Any = value.name

        override fun decode(json: Any?, path: String): E =
            values.firstOrNull { it.name == json } ?: throw DecodeException(path, "expected one of ${values.joinToString { it.name }}")
    }

    fun <T> list(item: Codec<T>): Codec<List<T>> = object : Codec<List<T>> {
        override fun encode(value: List<T>): Any = JSONArray().apply { for (v in value) put(item.encode(v)) }

        override fun decode(json: Any?, path: String): List<T> {
            if (json !is JSONArray) throw DecodeException(path, "expected an array")
            return List(json.length()) { item.decode(json.opt(it), "$path[$it]") }
        }
    }

    fun <T> map(item: Codec<T>): Codec<Map<String, T>> = object : Codec<Map<String, T>> {
        override fun encode(value: Map<String, T>): Any = JSONObject().apply { for ((k, v) in value) put(k, item.encode(v)) }

        override fun decode(json: Any?, path: String): Map<String, T> {
            if (json !is JSONObject) throw DecodeException(path, "expected an object")
            return json.keys().asSequence().associateWith { item.decode(json.opt(it), "$path.${shown(it)}") }
        }
    }

    fun <T : Any> nullable(codec: Codec<T>): Codec<T?> = object : Codec<T?> {
        override fun encode(value: T?): Any = if (value == null) JSONObject.NULL else codec.encode(value)
        override fun decode(json: Any?, path: String): T? = if (json == null || json == JSONObject.NULL) null else codec.decode(json, path)
    }

    fun <T : Any> size(codec: Codec<T>, min: Int, max: Int): Codec<T> = checked(codec, "size must be from $min to $max") {
        val size = when (it) {
            is String -> it.codePointCount(0, it.length)
            is Collection<*> -> it.size
            is Map<*, *> -> it.size
            else -> error("No size")
        }
        size in min..max
    }

    fun <T : Number> range(codec: Codec<T>, min: Long, max: Long): Codec<T> = checked(codec, "must be from $min to $max") { it.toLong() in min..max }

    fun pattern(codec: Codec<String>, regex: String): Codec<String> {
        val compiled = Regex(regex)
        return checked(codec, "must match $regex") { compiled.containsMatchIn(it) }
    }

    /** Untrusted names are cut, since they end up in error messages. */
    internal fun shown(name: String): String = if (name.length <= 64) name else name.take(64) + "..."

    private fun whole(json: Any?): Long? = when (json) {
        is Long, is Int, is Short, is Byte -> (json as Number).toLong()
        is BigInteger -> if (json.bitLength() < Long.SIZE_BITS) json.toLong() else null
        else -> null
    }

    private fun <T : Any> simple(read: (Any?, String) -> T): Codec<T> = object : Codec<T> {
        override fun encode(value: T): Any = value
        override fun decode(json: Any?, path: String): T = read(json, path)
    }

    private fun <T : Any> checked(codec: Codec<T>, rule: String, holds: (T) -> Boolean): Codec<T> = object : Codec<T> by codec {
        override fun decode(json: Any?, path: String): T = codec.decode(json, path).also { if (!holds(it)) throw DecodeException(path, rule) }
    }
}

/** Reads one JSON object that may only have [fields]; generated codecs use it. */
class ObjectReader(json: Any?, private val path: String, fields: Set<String>) {
    private val source = json as? JSONObject ?: throw DecodeException(path, "expected an object")

    init {
        for (key in source.keys()) if (key !in fields) throw DecodeException(path, "unknown field \"${Codecs.shown(key)}\"")
    }

    fun has(name: String): Boolean = source.has(name)

    fun <T> required(name: String, codec: Codec<T>): T {
        if (!source.has(name)) throw DecodeException("$path.$name", "is required")
        return codec.decode(source.opt(name), "$path.$name")
    }

    /** For a nullable property: a missing one is null. */
    fun <T> optional(name: String, codec: Codec<T?>): T? = if (source.has(name)) required(name, codec) else null

    companion object {
        /** The field that tells the variants of a sealed model apart. */
        const val TAG = "type"

        /** Runs a model's constructor, whose own checks count as problems of the input. */
        inline fun <T> build(path: String, create: () -> T): T = try {
            create()
        } catch (e: IllegalArgumentException) {
            throw DecodeException(path, e.message ?: "is not valid")
        }

        fun tag(json: Any?, path: String): String {
            if (json !is JSONObject) throw DecodeException(path, "expected an object")
            if (!json.has(TAG)) throw DecodeException("$path.$TAG", "is required")
            return Codecs.STRING.decode(json.opt(TAG), "$path.$TAG")
        }
    }
}
