package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.feature.common.at
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes messages one by one, so that a long conversation never has to fit into the memory. */
internal interface MessageWriter {
    /** [sender] is the name to show, [about] what a link or a place says of itself, [file] the path of the file within the zip. */
    fun add(message: ListMessages.Message, sender: String?, about: String?, file: String?)

    /** After the last one. */
    fun end()
}

/** For people: a line for each message. */
internal class TextWriter(private val out: Appendable) : MessageWriter {
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    override fun add(message: ListMessages.Message, sender: String?, about: String?, file: String?) {
        val text = when (val content = message.content) {
            is Element.Text -> content.text
            is Element.Other -> listOfNotNull("[${kindOf(content.kind)}]", about, file).joinToString(" ")
            else -> error("only sent")
        }
        out.append(time.format(Date(message.time * 1000))).append(' ').append(if (sender == null) "" else "$sender: ").append(text).append('\n')
    }

    override fun end() = Unit

    private fun kindOf(type: Int): String = when (type) {
        StoredMessage.PICTURE -> Strings.get(R.string.option_message_save_files_kinds_picture)
        StoredMessage.VOICE -> Strings.get(R.string.option_message_save_files_kinds_voice)
        StoredMessage.VIDEO -> Strings.get(R.string.option_message_save_files_kinds_video)
        StoredMessage.STICKER -> Strings.get(R.string.option_message_save_files_kinds_sticker)
        StoredMessage.FILE -> Strings.get(R.string.option_message_save_files_kinds_file)
        else -> Strings.get(R.string.feature_message_export_other, type)
    }
}

/** For programs: an array with an object for each message. */
internal class JsonWriter(private val out: Appendable) : MessageWriter {
    private var isFirst = true

    override fun add(message: ListMessages.Message, sender: String?, about: String?, file: String?) {
        val content = message.content
        val json = JSONObject().put("time", message.time).put("isOwn", message.isOwn).put("id", message.msgId).put("senderId", message.senderUid)
            .put("sender", sender).put("type", if (content is Element.Other) content.kind else StoredMessage.TEXT)
            .put("text", (content as? Element.Text)?.text ?: about).put("file", file)
        out.append(if (isFirst) "[\n" else ",\n").append(json.toString())
        isFirst = false
    }

    override fun end() {
        out.append(if (isFirst) "[]\n" else "\n]\n")
    }
}

/** What a link, a quote, a card or a place says of itself, in one line; null when it says nothing. */
internal fun aboutOf(message: StoredMessage): String? {
    val xml = message.xml ?: return null
    val app = xml.at("appmsg")
    val place = xml.at("location")
    return when {
        app != null -> listOf(app.textAt("title"), app.textAt("url"))
        place != null -> listOf(place.getAttribute("poiname"), place.getAttribute("label"))
        message.type == StoredMessage.CARD -> listOf(xml.getAttribute("nickname"))
        else -> emptyList()
    }.filter(String::isNotEmpty).joinToString(" ").ifEmpty { null }
}
