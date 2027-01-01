package me.dartcv.nuke.feature.message

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.chat.refillRows
import me.dartcv.nuke.feature.chat.watchRows
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject
import java.io.File
import java.util.WeakHashMap

/**
 * Texts of a chat can be shown with other words. Only what is drawn changes: WeChat's message stays as it is, for copying, quoting,
 * forwarding and the search too, and so does everybody else's.
 */
@Feature(id = "message.edit_display", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class,
        ChatScreenQueries.Talker::class, ChatScreenQueries.ShowText::class,
    ],
)
object EditDisplay : FeatureEntry {
    private const val MOST = 500
    private const val LONGEST = 5_000

    override fun FeatureScope.install() {
        val show = queries.method(ChatScreenQueries.ShowText)
        val book = JsonBook(File(folder, "texts.json"), ::JSONObject)
        // Both are used on the main thread alone.
        var texts = emptyMap<String, String>()
        val changed = WeakHashMap<View, String>()
        fun textViewsIn(row: View) = row.tree().filter(show.declaringClass::isInstance)

        // A row that was used before still belongs to its last message here.
        before(ChatScreenQueries.BindRow) {
            if (changed.isNotEmpty()) args[0]?.let { Members.fieldOrNull(it, "itemView") as View? }?.let(::textViewsIn)?.forEach(changed::remove)
        }
        watchRows { row ->
            val text = texts[keyOf(row.message)] ?: return@watchRows
            val view = row.content?.let(::textViewsIn)?.firstOrNull() ?: return@watchRows
            changed[view] = text
            Members.invoke(show, view, text, TextView.BufferType.NORMAL, null)
        }
        // WeChat may also do so a moment after it has filled the row.
        before(ChatScreenQueries.ShowText) { if (changed.isNotEmpty()) changed[receiver]?.let { args[0] = it } }

        fun load() = background {
            val saved = book.read().let { json -> json.keys().asSequence().associateWith(json::getString) }
            post {
                texts = saved
                refillRows()
            }
        }
        fun change(message: StoredMessage, text: String?) = background {
            val key = keyOf(message)
            book.change { json ->
                json.remove(key)
                if (text != null) json.put(key, text)
                while (json.length() > MOST) json.remove(json.keys().next())
            }
            load()
        }
        load()
        addToMessageMenu(R.string.menu_edit_display, "text", fits = { it.type == StoredMessage.TEXT && it.id != 0L }) { message ->
            val shown = texts[keyOf(message)]
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_message_edit_display_title),
                    text = Strings.get(R.string.feature_message_edit_display_hint),
                    input = TextInput(text = (shown ?: message.body).take(LONGEST), maxLength = LONGEST, lines = 4),
                    buttons = listOfNotNull(
                        DialogButton(Strings.get(R.string.web_cancel)),
                        shown?.let { DialogButton(Strings.get(R.string.feature_message_edit_display_restore)) { change(message, null) } },
                        DialogButton(Strings.get(R.string.feature_message_edit_display_change), isMain = true) { change(message, typed) },
                    ),
                )
            }
        }
    }

    private fun keyOf(message: StoredMessage) = "${message.talker} ${message.id}"
}
