package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.reflect.WireFields
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MomentsFileQueries
import java.io.File
import java.io.IOException
import java.io.InputStream

/** What a post has besides its text. WeChat's class for it is found by the numbers of its protobuf fields. */
internal class PostContent(post: StoredPost) {
    private val body = checkNotNull(Members.fieldOrNull(checkNotNull(post.content), "ContentObj")) { "WeChat's posts have no ContentObj" }
    private val fields = WireFields(body.javaClass)
    val title: String get() = fields.bytes(3).get(body) as String? ?: ""
    val url: String get() = fields.bytes(4).get(body) as String? ?: ""

    /** WeChat's objects for the pictures or for the video with its cover. */
    val media: List<Any> get() = (fields.bytes(5).get(body) as List<*>).filterNotNull()

    companion object {
        const val PICTURES = 1
        const val TEXT = 2
        const val LINK = 3
        const val VIDEO = 15
        const val LIVE_PICTURES = 54
    }
}

/**
 * Copies the pictures and the video of a post out of WeChat's cache, in formats that every app can read, and has WeChat load first
 * what is not there. Needs all of [MomentsFileQueries], and Open and ToPicture of MessageFileQueries. Waits for the disk and the network.
 */
internal class PostFiles(private val scope: FeatureScope, private val pause: () -> Unit = { Thread.sleep(500) }) {
    private val queries = scope.queries
    private val files = MessageFiles(scope)
    private val loader get() = Members.invoke(queries.method(MomentsFileQueries.Loader), null)

    /** In the order of [media]; null when one of them could not be loaded. */
    fun pictures(post: StoredPost, media: List<Any>, folder: File): List<File>? = media.mapIndexed { index, picture ->
        val load = queries.method(MomentsFileQueries.LoadPicture)
        val source = waitFor(
            { Members.invoke(load, loader, 0, picture, timeline(load.parameterTypes[2]), java.lang.Long.toUnsignedString(post.id)) },
            { Members.invoke(queries.method(MomentsFileQueries.PicturePath), null, picture) as String? },
        ) ?: return null
        readable(source, folder, "$index") ?: return null
    }

    /** The video and the picture that stands for it; null when it could not be loaded. */
    fun video(post: StoredPost, video: Any, folder: File): Pair<File, File>? {
        val load = queries.method(MomentsFileQueries.LoadVideo)
        val id = Members.call(post.info, "getLocalid")
        val source = waitFor(
            { Members.invoke(load, loader, post.info, video, timeline(load.parameterTypes[2]), true, "") },
            { Members.invoke(queries.method(MomentsFileQueries.VideoPath), null, id, video) as String? },
        ) ?: return null
        val cover = open(Members.invoke(queries.method(MomentsFileQueries.VideoCover), null, video) as String?) ?: return null.also { source.close() }
        val file = File(folder, "video.mp4")
        source.use { input -> file.outputStream().use { input.copyTo(it) } }
        return file to (readable(cover, folder, "cover") ?: return null)
    }

    private fun readable(source: InputStream, folder: File, name: String): File? = source.use {
        try {
            files.picture(it, moves = false).use { picture ->
                File(folder, "$name.${picture.type.extension}").apply { outputStream().use(picture::copyTo) }
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun waitFor(load: () -> Unit, path: () -> String?): InputStream? {
        open(path())?.let { return it }
        load()
        repeat(TRIES) {
            if (scope.isClosed) return null
            pause()
            open(path())?.let { return it }
        }
        return null
    }

    private fun open(path: String?): InputStream? = try {
        files.open(path)
    } catch (_: IOException) {
        null
    }

    /** WeChat's name for where a picture is shown, in an object of this class. */
    private fun timeline(type: Class<*>): Any = type.getDeclaredConstructor(String::class.java).apply { isAccessible = true }.newInstance("timeline")

    private companion object {
        const val TRIES = 60
    }
}
