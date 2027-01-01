package me.dartcv.nuke.feature.message

import android.content.Context
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.MessageFile
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.common.saveFile
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A long press on a message saves its voice, picture, video, sticker or document to the downloads. */
@Feature(id = "message.save_files", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class,
    ],
)
object SaveFiles : FeatureEntry {
    enum class Kind(internal val type: Int) {
        VOICE(StoredMessage.VOICE), STICKER(StoredMessage.STICKER), PICTURE(StoredMessage.PICTURE), VIDEO(StoredMessage.VIDEO), FILE(StoredMessage.FILE)
    }

    val kinds = enumSetOption(Kind.VOICE, Kind.STICKER, Kind.PICTURE, Kind.VIDEO, Kind.FILE)

    override fun FeatureScope.install() = installWith { name, file -> saveFile(name, file.type.mime, file::copyTo) }

    /** For tests, which have no storage. */
    internal fun FeatureScope.installWith(save: Context.(String, MessageFile) -> String) {
        val files = MessageFiles(this)
        fun fits(message: StoredMessage) = files.mayHave(message) &&
            (Kind.entries.firstOrNull { it.type == message.type } ?: Kind.FILE) in config[kinds]
        addToMessageMenu(R.string.menu_save, "download", ::fits) { message ->
            val context = ui.activity?.applicationContext ?: return@addToMessageMenu
            background {
                val place = try {
                    files.of(message)?.use { context.save(nameFor(message, it), it) }
                } catch (_: IOException) {
                    null
                }
                if (place == null) ui.toast(R.string.notice_save_missing) else ui.toast(R.string.notice_saved_to, place)
            }
        }
    }

    /** What has no name of its own is called by the time of the message. */
    private fun nameFor(message: StoredMessage, file: MessageFile): String =
        file.name.replace(UNSAFE, "_").ifEmpty { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date(message.createTime)) + "." + file.type.extension }

    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
}
