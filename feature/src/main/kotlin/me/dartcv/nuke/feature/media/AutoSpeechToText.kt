package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.chat.ChatRow
import me.dartcv.nuke.feature.chat.chatPart
import me.dartcv.nuke.feature.chat.openChat
import me.dartcv.nuke.feature.chat.watchRows
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Has WeChat turn the voices of others into text when a chat shows them. WeChat does them one after the other. */
@Feature(id = "media.auto_speech_to_text", category = Category.MEDIA, hotToggle = true)
@Requires(
    queries = [
        MediaQueries.Transcribe::class, MediaQueries.MessageBits::class, ChatScreenQueries.Part::class, ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
    ],
)
object AutoSpeechToText : FeatureEntry {
    /** Otherwise only those that the user has not heard. */
    val heard = boolOption()

    private const val MOST = 500

    override fun FeatureScope.install() {
        // A voice that failed, or whose text the user has hidden, is not done again.
        val asked = LinkedHashSet<String>()
        watchRows { row ->
            val message = row.message
            if (!isWanted(message)) return@watchRows
            // WeChat is still filling the row.
            post {
                if (!isWanted(message) || !asked.add("${message.talker}/${message.id}")) return@post
                if (asked.size > MOST) asked.remove(asked.first())
                transcribe(row)
            }
        }
    }

    private fun FeatureScope.isWanted(message: StoredMessage): Boolean {
        val voice = message.voice ?: return false
        // A second time would hide the text.
        val showsText = queries.field(MediaQueries.MessageBits).getInt(message.message) and SHOWS_TEXT != 0
        return !message.isOwn && !showsText && voice.lengthMs > 0 && (config[heard] || !voice.isHeard)
    }

    private fun FeatureScope.transcribe(row: ChatRow) {
        val chat = openChat() ?: return
        if (chat.peer != row.message.talker) return
        val transcribe = queries.method(MediaQueries.Transcribe)
        Members.invoke(transcribe, chatPart(chat.context, transcribe) ?: return, row.message.message, true, row.position, BY_THE_MENU, 0)
    }

    /** So WeChat does not take the voice for heard. */
    private const val BY_THE_MENU = 1
    private const val SHOWS_TEXT = 64
}
