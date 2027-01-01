package me.dartcv.nuke.feature.common

import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.MessageFileQueries
import java.io.FileNotFoundException
import java.io.InputStream

/** Stand-ins for the parts of WeChat that know the files of messages. A path here is the kind of the file and its name. */
@Suppress("UNUSED_PARAMETER")
internal object FakeFiles {
    enum class Kind { AUDIO, VIDEO, FILE }

    class Key(val kind: Kind, val name: String?) {
        companion object {
            @JvmField val MAKER = Maker()
        }
    }

    class Maker {
        fun make(message: TableMessage, kind: Kind, name: String?) = Key(kind, "of the key")
    }

    class Pictures {
        fun path(message: TableMessage): String? = "PICTURE/${message.field_imgPath}"
    }

    class Sticker(val path: String)

    class Stickers {
        fun bytes(sticker: Sticker): ByteArray? = all[sticker.path]
    }

    /** The files, by their paths. */
    val all = HashMap<String, ByteArray>()

    @JvmStatic fun path(key: Key, kind: Kind?, name: String?, a: Boolean?, b: String?, c: Boolean, leftOut: Int, d: Any?): String =
        "${key.kind}/${if (leftOut and 2 == 0) name else key.name}"
    @JvmStatic fun open(path: String): InputStream = all[path]?.inputStream() ?: throw FileNotFoundException(path)
    @JvmStatic fun pictures() = Pictures()
    @JvmStatic fun sticker(message: TableMessage) = Sticker("STICKER/${message.field_imgPath}")
    @JvmStatic fun stickers() = Stickers()
    @JvmStatic fun toGif(bytes: ByteArray): ByteArray = "GIF89a".toByteArray() + bytes
    @JvmStatic fun toPicture(bytes: ByteArray, a: Int, b: Int): ByteArray = "\u0089PNG\r\n\u001a\n".toByteArray(Charsets.ISO_8859_1) + bytes

    private fun method(owner: Class<*>, name: String) = owner.declaredMethods.single { it.name == name }
    val queries: Map<Query, Any> = mapOf(
        MessageFileQueries.Open to method(javaClass, "open"),
        MessageFileQueries.Key to method(Maker::class.java, "make"),
        MessageFileQueries.Path to method(javaClass, "path"),
        MessageFileQueries.PicturePath to method(Pictures::class.java, "path"),
        MessageFileQueries.Pictures to method(javaClass, "pictures"),
        MessageFileQueries.Sticker to method(javaClass, "sticker"),
        MessageFileQueries.StickerBytes to method(Stickers::class.java, "bytes"),
        MessageFileQueries.Stickers to method(javaClass, "stickers"),
        MessageFileQueries.ToGif to method(javaClass, "toGif"),
        MessageFileQueries.ToPicture to method(javaClass, "toPicture"),
    )
}
