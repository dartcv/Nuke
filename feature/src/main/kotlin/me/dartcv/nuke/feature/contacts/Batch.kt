package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.DeleteFriend
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Sends one text to several conversations, gives several friends a label or deletes them, each time after the user has chosen them. */
@Feature(id = "contacts.batch", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [ContactQueries.LabelPage::class], capabilities = [SendMessage::class, DeleteFriend::class, GetAccount::class])
object Batch : FeatureEntry {
    val send = actionOption()
    val label = actionOption()
    val delete = actionOption()

    /** As many as WeChat's own messages to several friends reach. */
    internal const val MOST = 200

    private val PAUSE_MS = 5_000L..12_000L
    private const val LONGEST_TEXT = 2_000

    override fun FeatureScope.install() {
        onTap(send) { chooseForText("", emptyList()) }
        onTap(label) {
            choose(R.string.option_contacts_batch_label_title, emptyList()) { ids ->
                val activity = ui.activity ?: return@choose
                activity.startActivity(
                    Intent(activity, queries.clazz(ContactQueries.LabelPage)).apply {
                        putExtra("Select_Contact", ids.joinToString(","))
                        putExtra("label_source", "label_source_Address")
                    },
                )
            }
        }
        onTap(delete) { chooseToDelete(emptyList()) }
    }

    private fun FeatureScope.chooseForText(text: String, chosen: List<String>) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.option_contacts_batch_send_title),
                input = TextInput(text = text, maxLength = LONGEST_TEXT, lines = 4),
                peers = PeerChoice(limit = MOST, chosen = chosen),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val content = Element.Text(typed)
                        ask(R.string.option_contacts_batch_send_title, R.string.contact_batch_send_ask, peers, { chooseForText(typed, it) }) { peer ->
                            caps.newCall(SendMessage, SendMessage.Request(peer, content)).execute()
                        }
                    },
                ),
            )
        }
    }

    private fun FeatureScope.chooseToDelete(chosen: List<String>): Unit = choose(R.string.option_contacts_batch_delete_title, chosen) { ids ->
        ask(R.string.option_contacts_batch_delete_title, R.string.contact_batch_delete_ask, ids, { chooseToDelete(it) }) { peer ->
            caps.newCall(DeleteFriend, DeleteFriend.Request(peer)).execute()
        }
    }

    private fun FeatureScope.choose(title: Int, chosen: List<String>, onChosen: (List<String>) -> Unit) {
        ui.dialog {
            DialogContent(
                title = Strings.get(title),
                peers = PeerChoice(groups = false, limit = MOST, chosen = chosen),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) { onChosen(peers) },
                ),
            )
        }
    }

    /** [question] names the number of [ids]. [again] gets those that are left when it ends early. */
    private fun FeatureScope.ask(title: Int, question: Int, ids: List<String>, again: (List<String>) -> Unit, action: (Peer) -> CapResult<*>) =
        confirm(Strings.get(title), Strings.get(question, ids.size)) {
            background {
                val account = accountNow()
                val records = RecordBook(folder)
                val record = records.add(Strings.get(title), Outcome.UNKNOWN)
                post {
                    oneByOne(Strings.get(title), ids.mapNotNull(Conversations::peerOf), PAUSE_MS, step = { peer ->
                        if (account == null || accountNow() != account) Strings.get(R.string.contact_other_account)
                        // Whatever it is, the next one would meet it too.
                        else (action(peer) as? CapResult.Err)?.error?.message
                    }) { done, problem ->
                        val count = Strings.get(R.string.contact_progress, done, ids.size)
                        background { records.finish(record, if (problem == null) Outcome.DONE else Outcome.FAILED, listOfNotNull(count, problem).joinToString("; ")) }
                        // The one with the problem may have been done all the same.
                        val left = ids.drop(if (problem == null) done else done + 1)
                        ui.dialog {
                            DialogContent(
                                title = Strings.get(title),
                                text = listOfNotNull(count, problem).joinToString("\n\n"),
                                buttons = listOfNotNull(
                                    DialogButton(Strings.get(R.string.web_close)),
                                    if (left.isEmpty()) null else DialogButton(Strings.get(R.string.contact_batch_rest), isMain = true) { again(left) },
                                ),
                            )
                        }
                    }
                }
            }
        }
}
