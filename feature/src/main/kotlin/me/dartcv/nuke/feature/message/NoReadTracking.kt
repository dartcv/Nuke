package me.dartcv.nuke.feature.message

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.ServerMessages
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * WeChat loads the pictures of a card as soon as the card is on the screen, wherever they are, so a picture on somebody's own server
 * tells them when it was read and from which address. Their addresses are taken out of a message before WeChat stores it.
 */
@Feature(id = "message.no_read_tracking", category = Category.MESSAGE, hotToggle = true)
@Requires(queries = [MessageQueries.Receive::class, MessageQueries.Received::class])
object NoReadTracking : FeatureEntry {
    private val KINDS = setOf(StoredMessage.APP, StoredMessage.STICKER, StoredMessage.CARD, StoredMessage.LOCATION, StoredMessage.PICTURE, StoredMessage.VIDEO)

    /** What the names of all that holds a picture have in them. Links that only a tap opens have other names. */
    private const val PICTURE = "[\\w:.]*(?:thumb|icon|avatar|head(?!er)|cover|img|image|pic|album|logo|photo|cdn|encrypt|extern)[\\w:.]*"
    private val IN_ELEMENT = Regex("(<($PICTURE)(?:\\s[^<>]*)?>)((?:<!\\[CDATA\\[.*?]]>|<!--.*?-->|[^<]++)*+)(?=</\\2\\s*>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val IN_ATTRIBUTE = Regex("(\\s$PICTURE\\s*=\\s*)(\"[^\"]*\"|'[^']*')", RegexOption.IGNORE_CASE)
    private val WRAPPING = Regex("<!\\[CDATA\\[|]]>|<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val ADDRESS = Regex("(?:https?:)?//", RegexOption.IGNORE_CASE)

    /** The servers of WeChat and its company, by the end of their names. */
    private val OWN = Regex("(?:https?:)?//(?:[\\w-]+\\.)*(?:qq\\.com|qpic\\.cn|qlogo\\.cn|gtimg\\.(?:cn|com)|wechat\\.com|weixin\\.com|tenpay\\.com)(?::\\d+)?(?:[/?#].*)?", RegexOption.IGNORE_CASE)

    override fun FeatureScope.install() {
        val message = queries.field(MessageQueries.Received)
        val messages = ServerMessages(message.type)
        before(MessageQueries.Receive) {
            val received = message.get(args[0]) ?: return@before
            if (messages.type(received) and 0xffff !in KINDS) return@before
            val content = messages.content(received)
            val clean = withoutForeignPictures(content)
            if (clean != content) messages.setContent(received, clean)
        }
    }

    internal fun withoutForeignPictures(xml: String): String {
        if ("//" !in xml && "&#" !in xml) return xml
        val elements = IN_ELEMENT.replace(xml) { if (isForeign(it.groupValues[3])) it.groupValues[1] else it.value }
        return IN_ATTRIBUTE.replace(elements) { if (isForeign(it.groupValues[2].drop(1).dropLast(1))) it.groupValues[1] + "\"\"" else it.value }
    }

    /** Nobody writes an address with letters as numbers but to hide it. */
    private fun isForeign(value: String): Boolean {
        val plain = WRAPPING.replace(value, "").trim()
        return "&#" in plain || ADDRESS.containsMatchIn(plain) && !OWN.matches(plain)
    }
}
