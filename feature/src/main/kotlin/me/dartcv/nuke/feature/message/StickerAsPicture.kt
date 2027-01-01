package me.dartcv.nuke.feature.message

import android.app.Activity
import android.content.Intent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.common.copyOf
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.io.IOException

/** The menu of a sticker opens it where WeChat shows pictures, to zoom in and to keep it like one. */
@Feature(id = "message.sticker_as_picture", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class, MessageFileQueries.PicturePage::class,
    ],
)
object StickerAsPicture : FeatureEntry {
    override fun FeatureScope.install() = installWith({ ui.activity }) { activity, picture ->
        activity.startActivity(
            Intent().setClassName(activity, queries.clazz(MessageFileQueries.PicturePage).name).putExtra("key_image_path", picture.path).putExtra("key_favorite", false),
        )
    }

    /** For tests, which have no pages. */
    internal fun FeatureScope.installWith(screen: () -> Activity?, open: (Activity, File) -> Unit) {
        val files = MessageFiles(this)
        addToMessageMenu(R.string.menu_as_picture, "max_window", fits = { it.type == StoredMessage.STICKER }) { message ->
            background {
                val picture = try {
                    files.of(message)?.use(::copyOf)
                } catch (_: IOException) {
                    null
                }
                if (picture == null) ui.toast(R.string.notice_save_missing) else post { screen()?.let { open(it, picture) } }
            }
        }
    }
}
