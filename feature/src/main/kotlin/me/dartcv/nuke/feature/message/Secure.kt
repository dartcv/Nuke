package me.dartcv.nuke.feature.message

import android.view.View
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.chat.onHold
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Holding the plus sign in a chat seals what the user has written and sends it; with nothing written it asks for the passphrase of the
 * chat. The menu of such a message opens it. Only what the user seals is sealed, and an opened text stands in a dialog and nowhere else.
 */
@Feature(id = "message.secure", category = Category.MESSAGE)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatInputQueries.Editor::class, ChatInputQueries.SetText::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
    ],
    capabilities = [SendMessage::class],
)
object Secure : FeatureEntry {
    private const val LEAST = 8

    /** WeChat cuts longer messages or refuses them. */
    private const val MOST_SEALED = 4_000

    override fun FeatureScope.install() {
        val secrets = Secrets(folder)
        onHold(ChatButton.PLUS, R.string.menu_secure) { activity, peer ->
            val setText = queries.method(ChatInputQueries.SetText)
            val bar = activity.window.decorView.shown(setText.declaringClass) ?: return@onHold
            val text = written(bar)
            background {
                val secret = secrets.of(peer)
                if (secret == null || text.isBlank()) post { ask(peer, secrets) } else {
                    val sealed = secret.seal(text)
                    if (sealed.length > MOST_SEALED) return@background ui.toast(R.string.notice_secure_long)
                    caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(sealed))).enqueue {
                        if (it is CapResult.Err) ui.toast(R.string.notice_repeat_failed)
                        // What the user has written in the meantime stays.
                        else post { if (bar.isShown && written(bar) == text) Members.invoke(setText, bar, "") }
                    }
                }
            }
        }
        addToMessageMenu(R.string.menu_secure_open, "eyes_on", fits = { it.type == StoredMessage.TEXT && Secret.isSealed(it.body) }) { message ->
            val peer = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
            val sealed = message.body
            background {
                val secret = secrets.of(peer)
                val text = secret?.open(sealed)
                when {
                    secret == null -> post { ask(peer, secrets) }
                    text == null -> ui.toast(R.string.notice_secure_wrong)
                    else -> post {
                        ui.dialog { DialogContent(Strings.get(R.string.menu_secure_open), text, buttons = listOf(DialogButton(Strings.get(R.string.web_close)))) }
                    }
                }
            }
        }
    }

    private fun FeatureScope.written(bar: View): String =
        (Members.invoke(queries.method(ChatInputQueries.Editor), bar)?.let { Members.call(it, "getText") } ?: "").toString()

    private fun FeatureScope.ask(peer: Peer, secrets: Secrets) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.dialog_secure_title),
                text = Strings.get(R.string.dialog_secure_text, LEAST),
                input = TextInput(maxLength = 200),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        if (typed.length < LEAST) ui.toast(R.string.notice_secure_short) else background {
                            secrets.set(peer, typed)
                            ui.toast(R.string.notice_secure_set)
                        }
                    },
                ),
            )
        }
    }

    /** The passphrases, in the feature's folder: whoever can read WeChat's files there can read its chats too. Waits for the disk. */
    internal class Secrets(private val folder: File) {
        private val known = ConcurrentHashMap<Peer, Secret>()

        fun of(peer: Peer): Secret? = known[peer] ?: fileOf(peer).takeIf(File::isFile)?.let { file -> Secret(file.readText()).also { known[peer] = it } }

        fun set(peer: Peer, passphrase: String) {
            fileOf(peer).writeText(passphrase)
            known[peer] = Secret(passphrase)
        }

        /** Its name does not say whose chat it is. */
        private fun fileOf(peer: Peer) =
            File(folder, MessageDigest.getInstance("SHA-256").digest(peer.id.toByteArray()).joinToString("") { "%02x".format(it) })
    }
}
