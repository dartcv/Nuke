package me.dartcv.nuke.feature.media

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.chat.onHold
import me.dartcv.nuke.host.ui.FilePicker
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Holding the microphone in a chat lets the user choose a sound, which goes out as a voice. */
@Feature(id = "media.send_voice_file", category = Category.MEDIA)
@Requires(
    queries = [ChatInputQueries.NameButton::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class],
    capabilities = [SendMessage::class],
)
object SendVoiceFile : FeatureEntry {
    /** Of a whole song, of which the first minute is sent. */
    private const val MOST_BYTES = 64L shl 20

    override fun FeatureScope.install() {
        val files = FilePicker(hooks, folder) { background(it) }
        onHold(ChatButton.VOICE, R.string.menu_voice_file) { activity, peer ->
            files.pick(activity, "audio/*", MOST_BYTES) { result ->
                when (result) {
                    is FilePicker.Result.Picked -> caps.newCall(SendMessage, SendMessage.Request(peer, Element.Voice(result.file.path))).enqueue {
                        if (it is CapResult.Err) ui.toast(R.string.notice_voice_file_failed)
                    }
                    is FilePicker.Result.Failed -> ui.toast(R.string.notice_voice_file_failed)
                    FilePicker.Result.Cancelled -> Unit
                }
            }
        }
    }
}
