package me.dartcv.nuke.capability.codec

/** Turns a model into org.json values and back. */
interface Codec<T> {
    fun encode(value: T): Any

    /** [path] says where [json] stands in the whole input, such as "$.peer.id"; throws [DecodeException]. */
    fun decode(json: Any?, path: String): T
}

/** The input is not what the schema asks for. The message names the place and the rule, never the value. */
class DecodeException(val path: String, val problem: String) : Exception("$path: $problem")
