package me.dartcv.nuke.feature.look

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A colour resource by day and by night. The [name] is what the app has for it. */
internal class ColorEntry(val name: String, val day: Int, val night: Int)

/**
 * Android's binary resource table with nothing but colours, to lay over those of an app. Each colour comes once for every
 * configuration and once for the night: Android takes one from here only where the app has none for a configuration that fits better.
 */
internal class ColorTable(private val packageName: String, private val packageId: Int, private val typeId: Int, private val entries: Map<Int, ColorEntry>) {
    fun encode(): ByteArray {
        val ids = entries.keys.sorted()
        val count = ids.last() + 1
        val names = strings(ids.map { entries.getValue(it).name })
        // The type is known by its place in this list.
        val types = strings(List(typeId) { if (it == typeId - 1) "color" else "none$it" })
        val spec = chunk(TYPE_SPEC, 16, 4 * count) {
            putInt(typeId).putInt(count)
            repeat(count) { putInt(if (it in entries) CHANGES_WITH_NIGHT else 0) }
        }
        val content = types + names + spec + values(ids, count, night = false) + values(ids, count, night = true)
        val body = chunk(PACKAGE, PACKAGE_HEADER, content.size) {
            putInt(packageId)
            for (i in 0 until 128) putShort((packageName.getOrNull(i)?.code ?: 0).toShort())
            putInt(PACKAGE_HEADER).putInt(0).putInt(PACKAGE_HEADER + types.size).putInt(0).putInt(0)
            put(content)
        }
        val global = strings(emptyList())
        return chunk(TABLE, 12, global.size + body.size) { putInt(1).put(global).put(body) }
    }

    private fun values(ids: List<Int>, count: Int, night: Boolean): ByteArray {
        val header = 20 + CONFIG
        return chunk(TYPE, header, 4 * count + ENTRY * ids.size) {
            putInt(typeId).putInt(count).putInt(header + 4 * count)
            putInt(CONFIG)
            val config = ByteArray(CONFIG - 4)
            if (night) config[UI_MODE - 4] = NIGHT_YES
            put(config)
            val places = ids.withIndex().associate { (place, id) -> id to place * ENTRY }
            repeat(count) { putInt(places[it] ?: -1) }
            ids.forEachIndexed { place, id ->
                val entry = entries.getValue(id)
                putShort(8).putShort(0).putInt(place)
                putShort(8).putShort(IS_COLOR).putInt(if (night) entry.night else entry.day)
            }
        }
    }

    private fun strings(all: List<String>): ByteArray {
        val encoded = all.map { text ->
            ByteBuffer.allocate(4 + 2 * text.length).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(text.length.toShort())
                for (char in text) putShort(char.code.toShort())
                putShort(0)
            }.array()
        }
        val size = encoded.sumOf { it.size }
        val padding = -size and 3
        return chunk(STRINGS, 28, 4 * all.size + size + padding) {
            putInt(all.size).putInt(0).putInt(0).putInt(if (all.isEmpty()) 0 else 28 + 4 * all.size).putInt(0)
            var place = 0
            for (text in encoded) {
                putInt(place)
                place += text.size
            }
            encoded.forEach(::put)
            put(ByteArray(padding))
        }
    }

    /** [size] is that of what follows the header. */
    private fun chunk(type: Int, header: Int, size: Int, write: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(header + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(type.toShort()).putShort(header.toShort()).putInt(header + size)
            write()
            check(!hasRemaining()) { "The chunk $type has another size" }
        }.array()

    private companion object {
        const val STRINGS = 0x0001
        const val TABLE = 0x0002
        const val PACKAGE = 0x0200
        const val TYPE = 0x0201
        const val TYPE_SPEC = 0x0202
        const val PACKAGE_HEADER = 288
        const val ENTRY = 16
        const val IS_COLOR: Short = 0x1c00
        const val CHANGES_WITH_NIGHT = 0x0200

        /** The size of a configuration, and where the night is in it. */
        const val CONFIG = 64
        const val UI_MODE = 29
        const val NIGHT_YES: Byte = 0x20
    }
}
