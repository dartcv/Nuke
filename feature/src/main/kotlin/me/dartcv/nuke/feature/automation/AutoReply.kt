package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.api.timeOption
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.time.LocalTime

/** Answers messages in the chosen conversations with texts of the user's own, by the words in them. */
@Feature(id = "automation.auto_reply", category = Category.AUTOMATION, hotToggle = true)
@Requires(
    capabilities = [GetAccount::class, SendMessage::class, ListFriends::class, ListGroups::class, ListGroupMembers::class],
    events = [MessageReceived::class],
)
object AutoReply : FeatureEntry {
    val chats = peerListOption()

    /** "word|other word=answer", or "*=answer" for everything; the first that fits counts. */
    val answers = stringListOption(50)
    val onlyMentions = boolOption(true)

    /** The time of day for answers, all day when both are the same. */
    val from = timeOption(0)
    val until = timeOption(0)
    val delaySeconds = intOption(5, 1..600)
    val perHour = intOption(6, 1..60)
    val perDay = intOption(50, 1..500)

    /** Replaced in tests. */
    internal var minute: () -> Int = { LocalTime.now().run { hour * 60 + minute } }

    override fun FeatureScope.install() {
        val answering = Answering(this, Rules(this))
        events.subscribe(MessageReceived, answering::arrived)
    }

    private class Rules(private val scope: FeatureScope) : AnswerRules {
        override val pause get() = scope.config[delaySeconds] * 1000L..scope.config[delaySeconds] * 2000L
        override val perHour get() = scope.config[AutoReply.perHour]
        override val perDay get() = scope.config[AutoReply.perDay]
        override val onlyMentions get() = scope.config[AutoReply.onlyMentions]

        override fun isWanted(message: MessageReceived.Payload) =
            message.peer.id in scope.config[chats] && isBetween(minute(), scope.config[from], scope.config[until]) && textFor(message) != null

        override fun answer(message: MessageReceived.Payload) = textFor(message)

        private fun textFor(message: MessageReceived.Payload) = answerTo((message.content as? Element.Text)?.text, scope.config[answers])
    }

    /** From an evening [until] the next morning, too. */
    internal fun isBetween(minute: Int, from: Int, until: Int): Boolean =
        if (from <= until) from == until || minute in from until until else minute >= from || minute < until

    /** [text] is null for what is no text, which only "*" answers. */
    internal fun answerTo(text: String?, answers: List<String>): String? = answers.firstNotNullOfOrNull { line ->
        val (words, answer) = line.split('=', limit = 2).takeIf { it.size == 2 } ?: return@firstNotNullOfOrNull null
        val isMeant = words.split('|').map(String::trim).any { it == "*" || it.isNotEmpty() && text?.contains(it, ignoreCase = true) == true }
        answer.trim().replace("\\n", "\n").takeIf { isMeant && it.isNotEmpty() }
    }
}
