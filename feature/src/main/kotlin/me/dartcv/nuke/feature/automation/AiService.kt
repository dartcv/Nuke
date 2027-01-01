package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.secretOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.JsonBook
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.security.MessageDigest

/** Where the AI features ask: the user's own provider. By itself it sends nothing. */
@Feature(id = "automation.ai_service", category = Category.AUTOMATION, hotToggle = true)
object AiService : FeatureEntry {
    /** Up to the part that is the same for all requests, such as https://example.com/v1. */
    val address = stringOption(maxLength = 300)
    val model = stringOption(maxLength = 100)
    val key = secretOption()
    val test = actionOption()

    override fun FeatureScope.install() {
        val owner = KeyOwner(File(folder, "key.json"))
        val create = { client(owner) }
        AiAccess.client = create
        onClose { if (AiAccess.client === create) AiAccess.client = null }
        val note = { background { AiClient.isSafe(address()) && owner.mayHave(address(), config[key].trim()) } }
        note()
        config.onChange(note)
        onTap(test) {
            ui.toast(R.string.ai_asking)
            background {
                try {
                    val answer = create().ask(listOf(AiClient.said("user", "Say hello in one short sentence."))).text
                    post { tell(Strings.get(R.string.ai_works), answer) }
                } catch (e: AiFailure) {
                    post { tell(e.message.orEmpty(), e.detail) }
                }
            }
        }
    }

    private fun FeatureScope.address() = config[address].trim().trimEnd('/')

    private fun FeatureScope.client(owner: KeyOwner): AiClient {
        val model = config[model].trim()
        val key = config[key].trim()
        if (address().isEmpty() || model.isEmpty()) throw AiFailure(Strings.get(R.string.ai_missing))
        if (!AiClient.isSafe(address())) throw AiFailure(Strings.get(R.string.ai_unsafe))
        if (!AiClient.isKey(key)) throw AiFailure(Strings.get(R.string.ai_bad_key))
        if (!owner.mayHave(address(), key)) throw AiFailure(Strings.get(R.string.ai_other_server))
        return AiClient(address(), model, key)
    }

    private fun FeatureScope.tell(title: String, text: String) {
        ui.dialog { DialogContent(title, text, buttons = listOf(DialogButton(Strings.get(R.string.web_confirm), isMain = true))) } ?: ui.toast(title)
    }

    /**
     * Remembers for which server a key was entered. Whoever changes the address, such as a program with a token for the module's
     * settings, does not get the key sent to a server of its own. Waits for files.
     */
    private class KeyOwner(file: File) {
        private val book = JsonBook(file, ::JSONObject)

        /** A new key belongs to the server of [address]. Entering the same one for another server takes deleting it first. */
        @Synchronized
        fun mayHave(address: String, key: String): Boolean {
            val server = URI(address).authority
            val known = book.read()
            if (key.isEmpty()) return true.also { if (known.has(KEY)) book.change { it.remove(KEY) } }
            val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
            if (known.optString(KEY) == hash) return known.optString(SERVER) == server
            book.change { it.put(KEY, hash).put(SERVER, server) }
            return true
        }

        private companion object {
            const val KEY = "key"
            const val SERVER = "server"
        }
    }
}
