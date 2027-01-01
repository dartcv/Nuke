package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a text sends it, or what the user makes of it, with a line of the user's own below it that looks like a quote. */
@Feature(id = "message.quote_note", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class],
    capabilities = [SendMessage::class],
)
object QuoteNote : FeatureEntry {
    private const val LONGEST = 5_000

    val note = stringOption(maxLength = 100)

    override fun FeatureScope.install() = addToMessageMenu(
        R.string.menu_quote_note, "pencil",
        fits = { it.type == StoredMessage.TEXT && Conversations.peerOf(it.talker) != null },
    ) { message ->
        val peer = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
        val line = config[note].trim()
        if (line.isEmpty()) return@addToMessageMenu ui.toast(R.string.feature_message_quote_note_missing)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.menu_quote_note),
                text = line,
                input = TextInput(text = message.body.take(LONGEST), maxLength = LONGEST, lines = 4),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_message_quote_note_send), isMain = true) {
                        caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(typed), line)).enqueue {
                            if (it is CapResult.Err) ui.toast(R.string.notice_repeat_failed)
                        }
                    },
                ),
            )
        }
    }
}
