package me.dartcv.nuke.feature.automation

import android.content.Context
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.moments.CommentPost
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spec.moments.ListPosts
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.Limit
import me.dartcv.nuke.feature.common.Quota
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the user's own JavaScript, which hears of new messages and uses the capabilities that the user ticked, both only in the
 * conversations chosen for it (docs/07). It has no network, no files and no page; there is no way to load a script from the net.
 */
@Feature(id = "automation.scripts", category = Category.AUTOMATION, hotToggle = true)
@Requires(queries = [MessageQueries.Application::class], capabilities = [GetAccount::class], events = [MessageReceived::class])
@Optional(
    capabilities = [
        ListFriends::class, ListGroups::class, ListGroupMembers::class, ListConversations::class, ListMessages::class, ListPosts::class, SendMessage::class,
        AddNote::class, MarkRead::class, MuteConversation::class, PinConversation::class, SetRemark::class, LikePost::class, CommentPost::class,
    ],
)
object Scripts : FeatureEntry {
    val add = actionOption()
    val file = fileOption("*/*", maxBytes = 64 shl 10)
    val addFile = actionOption()
    val manage = actionOption()

    /** Changes that one script makes, and that all of them make. */
    val perHour = intOption(20, 1..100)
    val perDay = intOption(100, 1..500)

    private const val MAX_CODE = 64 shl 10
    private const val MAX_CHATS = 50
    private const val START_MS = 5_000L

    override fun FeatureScope.install() = installWith { said, gone -> WebScriptBox(queries.method(MessageQueries.Application).invoke(null) as Context, said, gone) }

    /** For tests, which have no WebView. */
    internal fun FeatureScope.installWith(newBox: ((Long, String) -> Unit, () -> Unit) -> ScriptBox) {
        val runner = Runner(this, newBox)
        // The first WebView takes a while, and WeChat is starting.
        post(START_MS, runner::reload)
        onCloseUi(runner::close)
        events.subscribe(MessageReceived, runner::arrived)
        val pages = Pages(this, runner)
        onTap(add) { pages.askCode(null) }
        onTap(addFile) {
            background {
                val text = try {
                    config[file]?.readText()
                } catch (_: IOException) {
                    null
                }
                if (text == null || text.length > MAX_CODE) ui.toast(R.string.feature_automation_scripts_no_file) else post { pages.askCode(null, text) }
            }
        }
        onTap(manage) { pages.list() }
    }

    /** Keeps the scripts that are on running, and does what they ask for. */
    private class Runner(private val scope: FeatureScope, private val newBox: ((Long, String) -> Unit, () -> Unit) -> ScriptBox) {
        val book = ScriptBook(File(scope.folder, "scripts.json"))
        private val quota = Quota(File(scope.folder, "quota.json"))

        /** Main thread. */
        private var box: ScriptBox? = null

        /** Those that are on, by their ids. */
        @Volatile private var running = emptyMap<Long, Script>()

        /** What scripts logged, in the memory only: it may be what somebody wrote. */
        private val logs = ConcurrentHashMap<Long, List<String>>()

        /** Calls that have no answer yet, by script. */
        private val open = ConcurrentHashMap<Long, Int>()
        private var nextChange = 0L

        fun reload() = scope.background {
            val on = book.all().filter { it.isOn }.associateBy { it.id }
            scope.post { run(on) }
        }

        private fun run(on: Map<Long, Script>) {
            val before = running
            running = on
            val box = box ?: if (on.isEmpty()) return else newBox(::heard, ::gone).also { box = it }
            for (id in before.keys - on.keys) box.stop(id)
            for ((id, script) in on) {
                if (before[id]?.code == script.code) continue
                open.remove(id)
                box.start(id, script.code)
            }
            if (on.isEmpty()) close()
        }

        /** A script took too much memory. Nobody knows which, so none starts again before the user looks. */
        private fun gone() {
            for (id in running.keys) log(id, Strings.get(R.string.feature_automation_scripts_crashed))
            running = emptyMap()
            close()
        }

        fun close() {
            box?.close()
            box = null
        }

        fun arrived(message: MessageReceived.Payload) {
            val content = message.content
            val json = JSONObject().put("id", message.msgId).put("time", message.time).put("sender", message.senderUid)
                .put("peer", JSONObject().put("type", message.peer.type.name).put("id", message.peer.id))
                .put("text", (content as? Element.Text)?.text ?: JSONObject.NULL).put("kind", (content as? Element.Other)?.kind ?: 1)
            val wanted = running.values.filter { message.peer.id in it.chats }.ifEmpty { return }
            scope.post { for (script in wanted) box?.tell(script.id, JSONObject().put("kind", "message").put("message", json)) }
        }

        /** What a script says. It can be anything. */
        private fun heard(id: Long, json: String) {
            val said = try {
                JSONObject(json)
            } catch (_: JSONException) {
                return
            }
            when (said.optString("kind")) {
                "log" -> log(id, said.optString("text"))
                "call" -> {
                    val number = said.optLong("call")
                    if (open.merge(id, 1, Int::plus)!! > MAX_OPEN) {
                        open.merge(id, -1, Int::plus)
                        return answer(id, number, Answer(error = "too many calls at once"))
                    }
                    scope.background { call(id, number, said.optString("tool"), said.optJSONObject("input") ?: JSONObject()) }
                }
            }
        }

        private fun call(id: Long, number: Long, toolId: String, input: JSONObject) {
            fun finish(result: Answer) {
                open.merge(id, -1, Int::plus)
                answer(id, number, result)
            }
            val call = try {
                val tool = Tool.entries.firstOrNull { it.id == toolId } ?: return finish(Answer(error = "there is no such tool"))
                tool.prepare(input)
            } catch (e: DecodeException) {
                return finish(Answer(error = e.message))
            }
            refusal(id, call)?.let { return finish(Answer(error = it)) }
            if (!call.tool.changes) return finish(run(call))
            val account = scope.accountNow() ?: return finish(Answer(error = "nobody is logged in"))
            if (!quota.take(Limit("$id", scope.config[perHour], Limit.HOUR_MS), Limit("all", scope.config[perDay], Limit.DAY_MS))) {
                return finish(Answer(error = "the limit of the hour or the day is reached"))
            }
            // Changes come one after the other, as if somebody made them by hand.
            scope.post(pause()) {
                scope.background {
                    val problem = refusal(id, call) ?: if (scope.accountNow() != account) "the account has changed" else null
                    finish(if (problem != null) Answer(error = problem) else run(call))
                }
            }
        }

        /** Why the script may not do that, or null. The user may have changed something in the meantime. */
        private fun refusal(id: Long, call: ToolCall): String? {
            val script = running[id]
            return when {
                scope.isClosed || script == null -> "the script is off"
                call.tool !in script.tools -> "the user has not allowed ${call.tool.id}"
                call.conversation != null && call.conversation !in script.chats -> "the user has not allowed this conversation"
                !scope.isAvailable(call.tool.capability) -> "${call.tool.id} does not work now"
                else -> null
            }
        }

        private fun run(call: ToolCall): Answer = when (val result = call.execute(scope)) {
            is CapResult.Ok -> Answer(result.value)
            is CapResult.Err -> Answer(error = "${result.error.code}: ${result.error.message}")
        }

        @Synchronized
        private fun pause(): Long {
            val now = System.currentTimeMillis()
            nextChange = maxOf(now, nextChange.coerceAtMost(now + Limit.HOUR_MS)) + PAUSE_MS.random()
            return nextChange - now
        }

        private fun answer(id: Long, number: Long, result: Answer) {
            scope.post { box?.tell(id, JSONObject().put("kind", "answer").put("call", number).put("result", result.value ?: JSONObject.NULL).put("error", result.error ?: JSONObject.NULL)) }
        }

        private fun log(id: Long, text: String) {
            logs.merge(id, listOf("${dateText(System.currentTimeMillis(), "", "HH:mm:ss")} ${text.take(500)}")) { old, new -> (old + new).takeLast(MAX_LOG) }
        }

        fun logOf(id: Long): String = logs[id].orEmpty().joinToString("\n")

        private companion object {
            const val MAX_OPEN = 20
            const val MAX_LOG = 100
            val PAUSE_MS = 1_500L..5_000L
        }
    }

    private class Answer(val value: JSONObject? = null, val error: String? = null)

    /** The dialogs in which the user sets up scripts. */
    private class Pages(private val scope: FeatureScope, private val runner: Runner) {
        /** [script] is null for a new one. */
        fun askCode(script: Script?, text: String = script?.code.orEmpty()) {
            scope.ui.dialog {
                DialogContent(
                    Strings.get(R.string.feature_automation_scripts_code_title), Strings.get(R.string.feature_automation_scripts_code_text),
                    input = TextInput("nuke.onMessage(m => nuke.log(m.text))", text, MAX_CODE, lines = 10),
                    buttons = listOf(
                        cancel(),
                        DialogButton(Strings.get(R.string.feature_automation_scripts_next), isMain = true) {
                            if (script != null) save(script.copy(name = nameOf(typed), code = typed)) else askChats(Script(0, nameOf(typed), typed, emptyList(), emptySet(), isOn = true), isNew = true)
                        },
                    ),
                )
            }
        }

        private fun askChats(script: Script, isNew: Boolean) {
            fun go(chats: List<String>) = script.copy(chats = chats).let { if (isNew) askTools(it) else save(it) }
            scope.ui.dialog {
                DialogContent(
                    Strings.get(R.string.feature_automation_scripts_chats), Strings.get(R.string.feature_automation_scripts_chats_text),
                    peers = PeerChoice(limit = MAX_CHATS, chosen = script.chats),
                    buttons = listOf(
                        cancel(), DialogButton(Strings.get(R.string.feature_automation_scripts_none)) { go(emptyList()) },
                        DialogButton(Strings.get(R.string.feature_automation_scripts_next), isMain = true) { go(peers) },
                    ),
                )
            }
        }

        private fun askTools(script: Script) {
            scope.ui.dialog {
                DialogContent(
                    Strings.get(R.string.feature_automation_scripts_tools), Strings.get(R.string.feature_automation_scripts_tools_text),
                    Tool.entries.map { "${it.title} (${it.id})" }, limit = Tool.entries.size,
                    buttons = listOf(
                        cancel(), DialogButton(Strings.get(R.string.feature_automation_scripts_none)) { save(script.copy(tools = emptySet())) },
                        DialogButton(Strings.get(R.string.web_save), isMain = true) { chosen -> save(script.copy(tools = chosen.map(Tool.entries::get).toSet())) },
                    ),
                )
            }
        }

        fun list() = scope.background {
            val scripts = runner.book.all()
            if (scripts.isEmpty()) return@background scope.ui.toast(R.string.feature_automation_scripts_empty)
            val lines = scripts.map { Strings.get(if (it.isOn) R.string.feature_automation_scripts_is_on else R.string.feature_automation_scripts_is_off, it.name) }
            scope.post {
                scope.ui.dialog { DialogContent(Strings.get(R.string.option_automation_scripts_manage_title), items = lines, buttons = listOf(cancel()), onItem = { show(scripts[it]) }) }
            }
        }

        private fun show(script: Script) {
            val actions = listOf<Pair<Int, () -> Unit>>(
                (if (script.isOn) R.string.feature_automation_scripts_turn_off else R.string.feature_automation_scripts_turn_on) to { save(script.copy(isOn = !script.isOn)) },
                R.string.feature_automation_scripts_log to { showLog(script) },
                R.string.feature_automation_scripts_code to { askCode(script) },
                R.string.feature_automation_scripts_chats to { askChats(script, isNew = false) },
                R.string.feature_automation_scripts_tools to { askTools(script) },
                R.string.feature_automation_scripts_delete to {
                    scope.confirm(Strings.get(R.string.feature_automation_scripts_delete), script.name) {
                        scope.background {
                            runner.book.remove(script.id)
                            runner.reload()
                        }
                    }
                },
            )
            val allowed = script.tools.joinToString { it.title }.ifEmpty { Strings.get(R.string.feature_automation_scripts_none) }
            scope.ui.dialog {
                DialogContent(
                    script.name, Strings.get(R.string.feature_automation_scripts_state, script.chats.size, allowed), actions.map { Strings.get(it.first) },
                    buttons = listOf(cancel()), onItem = { actions[it].second() },
                )
            }
        }

        private fun showLog(script: Script) {
            val log = runner.logOf(script.id).ifEmpty { Strings.get(R.string.feature_automation_scripts_log_empty) }
            scope.ui.dialog { DialogContent(script.name, log, buttons = listOf(DialogButton(Strings.get(R.string.web_confirm), isMain = true))) }
        }

        private fun save(script: Script) = scope.background {
            runner.book.put(script)
            runner.reload()
            scope.ui.toast(R.string.feature_automation_scripts_saved)
        }

        private fun cancel() = DialogButton(Strings.get(R.string.web_cancel))

        /** What a comment on the first line says, or the start of the code. */
        private fun nameOf(code: String) = code.trim().lineSequence().first().removePrefix("//").trim().take(40).ifEmpty { "script" }
    }
}
