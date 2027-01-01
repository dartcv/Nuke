package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.chat.onHold
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Holding the plus sign in a chat sends the link card that the options describe. It comes from no app and no account, and nothing says otherwise. */
@Feature(id = "message.send_card", category = Category.MESSAGE)
@Requires(
    queries = [ChatInputQueries.NameButton::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class],
    capabilities = [SendMessage::class],
)
object SendCard : FeatureEntry {
    val title = stringOption(maxLength = 200)
    val text = stringOption(maxLength = 500)
    val url = stringOption(maxLength = 2_000)
    val picture = fileOption(side = 400)

    override fun FeatureScope.install() = onHold(ChatButton.PLUS, R.string.menu_send_card) { _, peer ->
        val card = card() ?: return@onHold ui.toast(R.string.notice_card_incomplete)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.menu_send_card),
                text = listOf(card.title, card.text, card.url).filter(String::isNotEmpty).joinToString("\n"),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        caps.newCall(SendMessage, SendMessage.Request(peer, card)).enqueue { if (it is CapResult.Err) ui.toast(R.string.notice_repeat_failed) }
                    },
                ),
            )
        }
    }

    /** Null while there is no title, or no address that a browser opens. */
    private fun FeatureScope.card(): Element.Link? {
        val address = config[url].trim()
        val isOfTheWeb = (address.startsWith("https://") || address.startsWith("http://")) && address.substringAfter("//").isNotEmpty() && address.none(Char::isWhitespace)
        val name = config[title].trim()
        return if (!isOfTheWeb || name.isEmpty()) null else Element.Link(name, address, config[text].trim(), config[picture]?.path)
    }
}
