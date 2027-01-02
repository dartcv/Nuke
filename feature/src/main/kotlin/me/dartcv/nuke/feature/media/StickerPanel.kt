package me.dartcv.nuke.feature.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.common.mediaTypeOf
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Holding the smiley in a chat opens the packs of pictures that the user has put aside. A tap or two send one as a sticker. */
@Feature(id = "media.sticker_panel", category = Category.MEDIA)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerPath::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class,
    ],
    capabilities = [SendMessage::class],
)
object StickerPanel : FeatureEntry {
    val doubleTap = boolOption(default = false)
    val closeAfter = boolOption(default = true)
    val large = boolOption(default = false)

    override fun FeatureScope.install() = Panel(this).install(ChatButton.STICKERS, StoredMessage.STICKER, R.string.menu_save_sticker_panel)

    internal class Panel(scope: FeatureScope) :
        FilesPanel(scope, R.string.feature_media_sticker_panel_title, mapOf("double_tap" to doubleTap, "close_after" to closeAfter, "large" to large)) {
        override val kind = FileTray.Kind.STICKERS
        override val accepts = "image/*"
        override fun contentOf(file: File) = Element.Sticker(file.path)
        override fun fits(file: File) = mediaTypeOf(file)?.extension in TYPES

        /** As it is, so that it moves, unless that is much for the page. */
        override fun pictureOf(file: File): String? {
            val type = mediaTypeOf(file) ?: return null
            if (file.length() <= MOST_AS_IT_IS) return url(type.mime, file.readBytes())
            val small = small(file) ?: return null
            return url("image/png", ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        }

        private fun url(mime: String, bytes: ByteArray) = "data:$mime;base64,${Base64.getEncoder().encodeToString(bytes)}"

        private fun small(file: File): Bitmap? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inSampleSize = maxOf(1, maxOf(options.outWidth, options.outHeight) / SIDE)
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeFile(file.path, options)
        }
    }

    private val TYPES = setOf("gif", "png", "jpg")
    private const val MOST_AS_IT_IS = 200L shl 10

    /** Pixels; a little more than the page has for one. */
    private const val SIDE = 320
}
