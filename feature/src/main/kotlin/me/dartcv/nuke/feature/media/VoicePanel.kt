package me.dartcv.nuke.feature.media

import android.content.Context
import android.view.View
import android.widget.TextView
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.common.dp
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

/** Holding the microphone in a chat opens the sounds that the user has put aside. A tap sends one as a voice. */
@Feature(id = "media.voice_panel", category = Category.MEDIA)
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
object VoicePanel : FeatureEntry {
    override fun FeatureScope.install() = Panel(this).install(ChatButton.VOICE, StoredMessage.VOICE, R.string.menu_save_voice_panel)

    private class Panel(scope: FeatureScope) : FilesPanel(scope, R.string.panel_voices, R.string.panel_voices_empty, columns = 1) {
        override val accepts = "audio/*"
        override fun contentOf(file: File) = Element.Voice(file.path)

        // Only playing it would tell, which sending does.
        override fun fits(file: File) = true

        override fun show(file: File, old: View?, context: Context): View = (old as TextView? ?: TextView(context).apply {
            val edge = context.dp(16f).toInt()
            setPadding(edge, edge, edge, edge)
            textSize = 16f
            maxLines = 2
        }).apply { text = file.nameWithoutExtension }
    }
}
