package me.dartcv.nuke.feature.common

import me.dartcv.nuke.host.reflect.WireFields
import java.lang.reflect.Field

/** Reads and changes messages as WeChat's server sends them, objects of [type]: what is changed before WeChat stores them, WeChat never sees. */
internal class ServerMessages(type: Class<*>) {
    private val wire = WireFields(type)
    private val from = wire.bytes(2)
    private val kind = wire.number(4)
    private val content = wire.bytes(5)
    private val source = wire.bytes(10)

    /** The server wraps some of its texts into objects with nothing else in them. */
    private val text = from.type.declaredFields.single { it.type == String::class.java }.apply { isAccessible = true }

    /** The conversation it came in. */
    fun from(message: Any): String = read(from, message)

    fun type(message: Any): Int = (kind.get(message) as Number).toInt()

    fun content(message: Any): String = read(content, message)

    fun setContent(message: Any, value: String) = text.set(content.get(message), value)

    /** XML of the server about the message, such as whom it mentions. */
    fun source(message: Any): String = source.get(message) as String? ?: ""

    fun setSource(message: Any, value: String) = source.set(message, value)

    private fun read(field: Field, message: Any) = field.get(message)?.let(text::get) as String? ?: ""
}
