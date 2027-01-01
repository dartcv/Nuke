package me.dartcv.nuke.feature.common

import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.MessageFileQueries
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.Modifier

/** A picture, voice, video, sticker or document. [name] is that of a document, empty for the others. */
internal class MessageFile(val name: String, val type: MediaType, private val source: InputStream, private val size: Long) : Closeable by source {
    /** Once. Throws when the file is not all there, as while WeChat still loads it. */
    fun copyTo(target: OutputStream) {
        val copied = source.copyTo(target)
        if (copied == 0L || copied < size) throw FileNotFoundException("$copied of $size bytes")
    }
}

/**
 * Puts [file] into the feature's folder for a page of WeChat that wants a path. Nothing tells when the page has done with it, so it
 * stays for a day. Waits for the disk.
 */
internal fun FeatureScope.copyOf(file: MessageFile): File {
    val now = System.currentTimeMillis()
    folder.listFiles().orEmpty().filter { now - it.lastModified() > DAY_MS }.forEach(File::delete)
    val copy = File(folder, "$now.${file.type.extension}")
    try {
        copy.outputStream().use(file::copyTo)
    } catch (e: IOException) {
        copy.delete()
        throw e
    }
    return copy
}

private const val DAY_MS = 24 * 3_600_000L

/** Finds the files of messages where WeChat has them. Needs all of [MessageFileQueries]. Waits for the disk. */
internal class MessageFiles(scope: FeatureScope) {
    private val queries = scope.queries

    /** Whether messages of this kind have a file. */
    fun mayHave(message: StoredMessage): Boolean = message.type in KINDS || isDocument(message)

    /** For the caller to close. Null when WeChat has not loaded the file yet, or no longer has it. */
    fun of(message: StoredMessage): MessageFile? = try {
        when {
            message.type == StoredMessage.PICTURE -> open(picturePath(message))?.let { picture(it, moves = false) }
            message.type == StoredMessage.STICKER -> sticker(message)?.let { picture(it, moves = true) }
            message.type == StoredMessage.VOICE -> open(path(message, "AUDIO", message.mediaPath))?.let { MessageFile("", mediaTypeOf(it.peek()) ?: SILK, it, 0) }
            message.type == StoredMessage.VIDEO -> open(path(message, "VIDEO", message.mediaPath))?.let {
                MessageFile("", mediaTypeOf(it.peek()) ?: UNKNOWN, it, message.xml?.at("videomsg")?.getAttribute("length")?.toLongOrNull() ?: 0)
            }
            isDocument(message) -> message.xml?.at("appmsg")?.let { about ->
                open(path(message, "FILE", null))?.let {
                    MessageFile(about.textAt("title"), UNKNOWN, it, about.textAt("appattach", "totallen").toLongOrNull() ?: 0)
                }
            }
            else -> null
        }
    } catch (_: IOException) {
        null
    }

    private fun isDocument(message: StoredMessage) = message.type == StoredMessage.FILE ||
        message.type == StoredMessage.APP && message.xml?.textAt("appmsg", "type") == DOCUMENT

    private fun picturePath(message: StoredMessage): String? =
        Members.invoke(queries.method(MessageFileQueries.PicturePath), Members.invoke(queries.method(MessageFileQueries.Pictures), null), message.message) as String?

    /** [kind] is a name in WeChat's list of the files that a message can have, [name] what the message calls it. */
    private fun path(message: StoredMessage, kind: String, name: String?): String? {
        val newKey = queries.method(MessageFileQueries.Key)
        // The keys' class has the object that makes them in a static field.
        val maker = newKey.returnType.declaredFields.single { it.type == newKey.declaringClass && Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }
        val kindOf = newKey.parameterTypes[1].enumConstants.orEmpty().single { (it as Enum<*>).name == kind }
        val key = Members.invoke(newKey, maker.get(null), message.message, kindOf, name)
        return Members.invoke(queries.method(MessageFileQueries.Path), null, key, null, name, null, null, false, ONLY_THE_NAME, null) as String?
    }

    /** The file at a path in WeChat's own file system. Needs Open alone. */
    fun open(path: String?): InputStream? =
        if (path.isNullOrEmpty()) null else (Members.invoke(queries.method(MessageFileQueries.Open), null, path) as InputStream?)?.buffered()

    private fun sticker(message: StoredMessage): InputStream? {
        val sticker = Members.invoke(queries.method(MessageFileQueries.Sticker), null, message.message) ?: return null
        val reader = Members.invoke(queries.method(MessageFileQueries.Stickers), null)
        return (Members.invoke(queries.method(MessageFileQueries.StickerBytes), reader, sticker) as ByteArray?)?.let(::ByteArrayInputStream)
    }

    /** Pictures of WeChat's own format become those that others can read. Needs ToPicture, and ToGif for one that [moves]. */
    fun picture(source: InputStream, moves: Boolean): MessageFile {
        val start = source.peek()
        if (!start.toString(Charsets.ISO_8859_1).startsWith("wxgf")) return MessageFile("", mediaTypeOf(start) ?: UNKNOWN, source, 0)
        val bytes = source.use { it.readBytes() }
        val result = if (moves) Members.invoke(queries.method(MessageFileQueries.ToGif), null, bytes)
        else Members.invoke(queries.method(MessageFileQueries.ToPicture), null, bytes, 0, 0)
        val picture = result as ByteArray? ?: throw IOException("WeChat cannot read its own picture")
        return MessageFile("", mediaTypeOf(picture) ?: UNKNOWN, picture.inputStream(), 0)
    }

    companion object {
        private val KINDS = setOf(StoredMessage.PICTURE, StoredMessage.VOICE, StoredMessage.VIDEO, StoredMessage.STICKER)

        /** The type of an app message that is a file. */
        private const val DOCUMENT = "6"

        /** All bits for what is left out but that for the name. */
        private const val ONLY_THE_NAME = 1 or 4 or 8 or 16

        /** The voices of WeChat, for which there is no official type. */
        private val SILK = MediaType("application/octet-stream", "silk")

        /** Also for documents: whatever they are, they keep the name that they have. */
        private val UNKNOWN = MediaType("application/octet-stream", "bin")

        /** The first bytes, which are then still to be read. */
        private fun InputStream.peek(): ByteArray {
            val start = ByteArray(16)
            mark(start.size)
            var size = 0
            while (size < start.size) size += read(start, size, start.size - size).takeIf { it > 0 } ?: break
            reset()
            return start.copyOf(size)
        }
    }
}
