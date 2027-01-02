package me.dartcv.nuke.feature.media

import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.query.defs.VoiceQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File

/** Holding the microphone in a chat opens the packs of sounds that the user has put aside. A tap or two send one as a voice. */
@Feature(id = "media.voice_panel", category = Category.MEDIA)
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
@Optional(queries = [VoiceQueries.Rate::class, VoiceQueries.Open::class, VoiceQueries.Decode::class, VoiceQueries.Close::class])
object VoicePanel : FeatureEntry {
    val doubleTap = boolOption(default = false)
    val closeAfter = boolOption(default = true)

    override fun FeatureScope.install() = Panel(this).install(ChatButton.VOICE, StoredMessage.VOICE, R.string.menu_save_voice_panel)

    internal class Panel(scope: FeatureScope) :
        FilesPanel(scope, R.string.feature_media_voice_panel_title, mapOf("double_tap" to doubleTap, "close_after" to closeAfter)) {
        private val player = SoundPlayer(scope)

        override val kind = FileTray.Kind.VOICES
        override val accepts = "audio/*"
        override fun contentOf(file: File) = Element.Voice(file.path)

        // Only playing it would tell, which sending does.
        override fun fits(file: File) = true

        override fun lengthOf(file: File) = SoundPlayer.lengthOf(file)
        override fun play(file: File) = player.play(file)
        override fun stop() = player.stop()
    }
}
