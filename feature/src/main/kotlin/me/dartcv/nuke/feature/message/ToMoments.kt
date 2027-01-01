package me.dartcv.nuke.feature.message

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.copyOf
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.io.IOException

/** The menu of a text, picture, video or link opens WeChat's page for a new post in Moments with it. Nothing is posted by itself. */
@Feature(id = "message.to_moments", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class, MomentsQueries.Editor::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class,
    ],
)
object ToMoments : FeatureEntry {
    /** What the page's intent calls its kinds of posts. */
    private const val PICTURES = 0
    private const val LINK = 1
    private const val TEXT = 9
    private const val VIDEO = 14

    override fun FeatureScope.install() = installWith({ ui.activity }, ::firstFrame) { activity, post ->
        val intent = Intent().setClassName(activity, queries.clazz(MomentsQueries.Editor).name)
        for ((name, value) in post) when (value) {
            is Int -> intent.putExtra(name, value)
            is List<*> -> intent.putStringArrayListExtra(name, value.mapTo(ArrayList()) { it as String })
            else -> intent.putExtra(name, value as String)
        }
        activity.startActivity(intent)
    }

    /** For tests, which have neither pages nor pictures. */
    internal fun FeatureScope.installWith(screen: () -> Activity?, preview: (File, File) -> Unit, open: (Activity, Map<String, Any>) -> Unit) {
        val files = MessageFiles(this)
        addToMessageMenu(
            R.string.menu_to_moments, "camera",
            fits = { it.type == StoredMessage.TEXT || it.type == StoredMessage.PICTURE || it.type == StoredMessage.VIDEO || it.link != null },
        ) { message ->
            background {
                val content = try {
                    postOf(message, files, preview)
                } catch (_: IOException) {
                    null
                }
                if (content == null) return@background ui.toast(R.string.notice_save_missing)
                post { screen()?.let { open(it, content) } }
            }
        }
    }

    private fun FeatureScope.postOf(message: StoredMessage, files: MessageFiles, preview: (File, File) -> Unit): Map<String, Any>? = when (message.type) {
        StoredMessage.TEXT -> mapOf("Ksnsupload_type" to TEXT, "Kdescription" to message.body)
        StoredMessage.PICTURE -> files.of(message)?.use { mapOf("Ksnsupload_type" to PICTURES, "sns_kemdia_path_list" to listOf(copyOf(it).path)) }
        StoredMessage.VIDEO -> files.of(message)?.use {
            val video = copyOf(it)
            val picture = File("${video.path}.jpg")
            preview(video, picture)
            mapOf("Ksnsupload_type" to VIDEO, "KSightPath" to video.path, "KSightThumbPath" to picture.path)
        }
        else -> message.link?.let { (url, title) -> mapOf("Ksnsupload_type" to LINK, "Ksnsupload_link" to url, "Ksnsupload_title" to title) }
    }

    private fun firstFrame(video: File, target: File) {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(video.path)
            val frame = reader.frameAtTime ?: throw IOException("The video has no picture")
            target.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        } catch (e: RuntimeException) {
            // Its way to say that it cannot read the file.
            throw IOException(e)
        } finally {
            reader.release()
        }
    }

    /** The address and the title of a web page; null when the message is something else. */
    private val StoredMessage.link: Pair<String, String>? get() {
        if (!isApp) return null
        val about = xml?.at("appmsg") ?: return null
        val url = about.textAt("url")
        return if (about.textAt("type") == "5" && (url.startsWith("https://") || url.startsWith("http://"))) url to about.textAt("title") else null
    }
}
