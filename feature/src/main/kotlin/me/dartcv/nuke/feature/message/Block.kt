package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.namesIn
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.service.splitSender
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject
import java.io.File

/**
 * Messages with certain words, or of certain members of a group, are dropped as they come, as WeChat drops what it does not want: they
 * are not stored, not counted and not told of.
 */
@Feature(id = "message.block", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        MessageQueries.Receive::class, MessageQueries.Received::class, MessageQueries.ReceivedFrom::class,
        MessageQueries.ReceivedContent::class, MessageQueries.ReceivedType::class,
    ],
    capabilities = [GetAccount::class, ListFriends::class, ListGroups::class, ListGroupMembers::class],
)
object Block : FeatureEntry {
    val words = stringListOption()

    /** Where the words count; everywhere when there are none. */
    val chats = peerListOption(official = true)
    val people = actionOption()

    /** What people write or send. Recalls, orders of WeChat to itself and the like always come through. */
    private val KINDS = setOf(
        StoredMessage.TEXT, StoredMessage.PICTURE, StoredMessage.VOICE, StoredMessage.CARD, StoredMessage.VIDEO, StoredMessage.STICKER,
        StoredMessage.LOCATION, StoredMessage.APP,
    )
    private val TITLE = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)

    /** Transfers and red packets. */
    private val MONEY = Regex("<type>200[01]</type>")

    override fun FeatureScope.install() {
        val message = queries.field(MessageQueries.Received)
        val from = queries.field(MessageQueries.ReceivedFrom)
        val content = queries.field(MessageQueries.ReceivedContent)
        val type = queries.field(MessageQueries.ReceivedType)
        // WeChat's server wraps its texts into objects with nothing else in them.
        val text = from.type.declaredFields.single { it.type == String::class.java }.apply { isAccessible = true }
        fun textOf(wrapped: Any?) = wrapped?.let(text::get) as String? ?: ""

        val book = JsonBook(File(folder, "members.json"), ::JSONObject)
        // What the book has: a group and its member, and what both were called. Replaced as a whole, since messages come on other threads.
        val members = object { @Volatile var all = emptyMap<String, String>() }
        val account = object { @Volatile var id: String? = null }
        fun load() = background { members.all = book.read().let { json -> json.keys().asSequence().associateWith(json::getString) } }
        load()
        background { account.id = accountNow() }

        before(MessageQueries.Receive) {
            val received = message.get(args[0]) ?: return@before
            if (type.getInt(received) !in KINDS) return@before
            val own = account.id ?: return@before background { account.id = accountNow() }
            val chat = textOf(from.get(received))
            // What the user sent with another device comes this way too.
            if (chat == own) return@before
            val isGroup = Conversations.isGroup(chat)
            val whole = textOf(content.get(received))
            val (sender, body) = if (isGroup) splitSender(whole) else chat to whole
            if (sender == own || MONEY.containsMatchIn(body)) return@before
            if (isGroup && keyOf(chat, sender ?: return@before) in members.all || hasWord(chat, type.getInt(received), body)) returnEarly(null)
        }

        addToMessageMenu(
            R.string.menu_block_member, "eyes_off", fits = { it.isInGroup && !it.isOwn && !it.isNote && it.sender != null },
        ) { shown ->
            val sender = shown.sender ?: return@addToMessageMenu
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.menu_block_member),
                    text = Strings.get(R.string.feature_message_block_question),
                    buttons = listOf(
                        DialogButton(Strings.get(R.string.web_cancel)),
                        DialogButton(Strings.get(R.string.feature_message_block_start), isMain = true) {
                            background {
                                val names = Conversations.peerOf(shown.talker)?.let { namesIn(it) }.orEmpty()
                                val name = "${names[sender] ?: sender}\n${names[shown.talker] ?: shown.talker}"
                                book.change { it.put(keyOf(shown.talker, sender), name) }
                                load()
                                ui.toast(R.string.feature_message_block_done)
                            }
                        },
                    ),
                )
            }
        }
        onTap(people) {
            val all = members.all.toList()
            if (all.isEmpty()) return@onTap ui.toast(R.string.feature_message_block_nobody)
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.option_message_block_people_title),
                    text = Strings.get(R.string.feature_message_block_again),
                    items = all.map { (_, name) -> name },
                    limit = all.size,
                    buttons = listOf(
                        DialogButton(Strings.get(R.string.web_cancel)),
                        DialogButton(Strings.get(R.string.feature_message_block_allow), isMain = true) { chosen ->
                            background {
                                book.change { json -> chosen.forEach { json.remove(all[it].first) } }
                                load()
                            }
                        },
                    ),
                )
            }
        }
    }

    private fun FeatureScope.hasWord(chat: String, type: Int, body: String): Boolean {
        val unwanted = config[words].filter(String::isNotBlank)
        if (unwanted.isEmpty() || config[chats].let { it.isNotEmpty() && chat !in it }) return false
        val text = when (type) {
            StoredMessage.TEXT -> body
            StoredMessage.APP -> TITLE.find(body)?.groupValues?.get(1) ?: return false
            else -> return false
        }
        return unwanted.any { text.contains(it.trim(), ignoreCase = true) }
    }

    private fun keyOf(chat: String, member: String) = "$chat $member"
}
