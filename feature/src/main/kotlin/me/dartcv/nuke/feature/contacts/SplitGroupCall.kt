package me.dartcv.nuke.feature.contacts

import android.os.Handler
import android.os.Looper
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.TalkRoomQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Starts a short talk-room session for a made-up split group and ends it again, over and over. WeChat tells the group of
 * each session as it would for a real call; only do this where everyone in the group agrees to it. One run at a time.
 */
@Feature(id = "contacts.split_group_call", category = Category.CONTACTS)
@Requires(queries = [TalkRoomQueries.Enter::class, TalkRoomQueries.Server::class, TalkRoomQueries.Exit::class])
object SplitGroupCall : FeatureEntry {
    val call = actionOption()

    private val running = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private const val DURATION_MS = 3_000L
    private const val MOST = 50

    override fun FeatureScope.install() = onTap(call) {
        if (!running.compareAndSet(false, true)) return@onTap ui.toast(R.string.notice_split_call_running)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_split_group_call_title),
                text = Strings.get(R.string.feature_contacts_split_group_call_text),
                peers = PeerChoice(groups = true, limit = 1),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)) { running.set(false) },
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val group = peers.firstOrNull()
                        if (group == null || !Conversations.isGroup(group)) {
                            running.set(false)
                            ui.toast(R.string.feature_contacts_split_group_only_group)
                            return@DialogButton
                        }
                        askCount(group)
                    },
                ),
                onCancel = { running.set(false) },
            )
        }
    }

    private fun FeatureScope.askCount(group: String) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_split_group_call_title),
                text = Strings.get(R.string.feature_contacts_split_group_call_count),
                input = TextInput(hint = "1", text = "1", maxLength = 3),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)) { running.set(false) },
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val count = typed.trim().toIntOrNull()
                        if (count == null || count !in 1..MOST) {
                            running.set(false)
                            ui.toast(R.string.feature_contacts_split_group_call_range, MOST)
                        } else {
                            run(group, count)
                        }
                    },
                ),
                onCancel = { running.set(false) },
            )
        }
    }

    private fun FeatureScope.run(group: String, count: Int) {
        val enter = queries.method(TalkRoomQueries.Enter)
        val serverOf = queries.method(TalkRoomQueries.Server)
        val exit = queries.method(TalkRoomQueries.Exit)
        background {
            try {
                val server = Members.invoke(serverOf, null) ?: return@background
                repeat(count) {
                    if (isClosed) return@background
                    val id = fakeGroupId(group)
                    onMain { Members.invoke(enter, server, id, 0) }
                    Thread.sleep(DURATION_MS)
                    onMain { runCatching { Members.invoke(exit, server) } }
                    Thread.sleep(200L)
                }
            } catch (_: Throwable) {
                // The next attempt may work; a closed feature stops the loop above.
            } finally {
                running.set(false)
                post { if (!isClosed) ui.toast(R.string.feature_contacts_split_group_call_done) }
            }
        }
    }

    private fun onMain(action: () -> Unit) {
        val latch = CountDownLatch(1)
        main.post {
            try {
                action()
            } finally {
                latch.countDown()
            }
        }
        latch.await(5, TimeUnit.SECONDS)
    }

    internal fun fakeGroupId(group: String): String {
        val suffix = buildString {
            repeat(Random.nextInt(1, 4)) { append(Random.nextInt(0x4E00, 0x9FA5 + 1).toChar()) }
        }
        return group.substringBefore("@") + suffix + "@chatroom"
    }
}
