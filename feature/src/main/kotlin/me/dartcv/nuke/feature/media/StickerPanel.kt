package me.dartcv.nuke.feature.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.AbsListView
import android.widget.ImageView
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.common.dp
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
import java.io.File

/** Holding the smiley in a chat opens the pictures that the user has put aside. A tap sends one as a sticker. */
@Feature(id = "media.sticker_panel", category = Category.MEDIA)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class,
    ],
    capabilities = [SendMessage::class],
)
object StickerPanel : FeatureEntry {
    private const val COLUMNS = 4
    private const val SIDE_DP = 88f

    /** More than fit on a screen. */
    private const val KEPT = 64

    override fun FeatureScope.install() = Panel(this).install(ChatButton.STICKERS, StoredMessage.STICKER, R.string.menu_save_sticker_panel)

    private class Panel(private val scope: FeatureScope) : FilesPanel(scope, R.string.panel_stickers, R.string.panel_stickers_empty, COLUMNS) {
        private val small = LruCache<File, Bitmap>(KEPT)

        override val accepts = "image/*"
        override fun contentOf(file: File) = Element.Sticker(file.path)
        override fun fits(file: File) = mediaTypeOf(file)?.extension in TYPES

        override fun show(file: File, old: View?, context: Context): View {
            val side = context.dp(SIDE_DP).toInt()
            val view = old as ImageView? ?: ImageView(context).apply {
                val edge = context.dp(8f).toInt()
                setPadding(edge, edge, edge, edge)
                layoutParams = AbsListView.LayoutParams(MATCH_PARENT, side)
            }
            val known = small.get(file)
            view.tag = file
            view.setImageBitmap(known)
            if (known == null) scope.background {
                val bitmap = read(file, side) ?: return@background
                scope.post {
                    small.put(file, bitmap)
                    // The view may show another one by now.
                    if (view.tag == file) view.setImageBitmap(bitmap)
                }
            }
            return view
        }

        private fun read(file: File, side: Int): Bitmap? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inSampleSize = maxOf(1, minOf(options.outWidth, options.outHeight) / side)
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeFile(file.path, options)
        }
    }

    private val TYPES = setOf("gif", "png", "jpg")
}
