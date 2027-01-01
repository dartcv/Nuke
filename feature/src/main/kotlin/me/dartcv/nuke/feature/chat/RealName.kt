package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.runtime.hook.opt
import android.os.Handler
import android.os.Looper
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.protocol.CgiSend
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.RealNameQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * Tries the common Chinese surnames as the first character of a group member's real name through WeChat's own transfer
 * check. Each try asks the server to place a transfer; it does not confirm it, so no money moves. A wrong surname is
 * answered with a fixed code; the right one is accepted and its displayed name returned.
 */
@Feature(id = "chat.real_name", category = Category.CHAT)
@Requires(
    queries = [
        RealNameQueries.TransferScene::class, RealNameQueries.OnEnd::class, RealNameQueries.Queue::class,
        RealNameQueries.QueueInstance::class, RealNameQueries.QueueAdd::class,
    ],
    capabilities = [CgiSend::class, ListGroupMembers::class, ListFriends::class],
)
object RealName : FeatureEntry {
    val probe = actionOption()
    val show = actionOption()

    private const val WRONG_NAME = "268502266"
    private const val BEFORE_TRANSFER_URI = "/cgi-bin/mmpay-bin/beforetransfer"
    private const val BEFORE_TRANSFER_CGI = 2783
    private const val TIMEOUT_MS = 5_000L
    private const val GUESS_DELAY_MS = 1_500L

    private class Request(
        val memberId: String,
        val groupId: String?,
        val maskedName: String,
        val key: String,
        val nickname: String,
        val amount: Double,
        val reserves: String,
    )

    private val pending = ConcurrentHashMap<Any, CompletableFuture<JSONObject?>>()
    private val main = Handler(Looper.getMainLooper())
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun FeatureScope.install() {
        after(RealNameQueries.OnEnd) {
            val awaited = pending.remove(receiver) ?: return@after
            awaited.complete(args.opt(2) as? JSONObject)
        }
        onTap(probe) {
            if (!running.compareAndSet(false, true)) return@onTap ui.toast(R.string.notice_forge_running)
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_chat_real_name_title),
                    text = Strings.get(R.string.feature_chat_real_name_text),
                    peers = PeerChoice(groups = true, limit = 1),
                    buttons = listOf(
                        DialogButton(Strings.get(R.string.web_cancel)) { running.set(false) },
                        DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                            val group = peers.firstOrNull() ?: run { running.set(false); return@DialogButton ui.toast(R.string.notice_pick_peer) }
                            chooseMember(group)
                        },
                    ),
                    onCancel = { running.set(false) },
                )
            }
        }
        onTap(show) {
            val names = storedNames()
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_chat_real_name_stored_title),
                    text = if (names.isEmpty()) Strings.get(R.string.feature_chat_real_name_none) else names.entries.joinToString("\n") { "${it.key}: ${it.value}" },
                    buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
                )
            }
        }
    }

    private fun FeatureScope.chooseMember(group: String) {
        background {
            val members = (caps.newCall(ListGroupMembers, ListGroupMembers.Request(group)).execute() as? CapResult.Ok)?.value?.members.orEmpty()
            val friends = (caps.newCall(ListFriends, ListFriends.Request(offset = 0, limit = 500)).execute() as? CapResult.Ok)?.value?.friends.orEmpty()
            post {
                if (members.isEmpty()) {
                    running.set(false)
                    ui.toast(R.string.feature_chat_real_name_no_members)
                    return@post
                }
                val labels = members.map { member -> listOf(member.name, member.nickname, member.id).firstOrNull { !it.isNullOrBlank() } + " (${member.id})" }
                ui.dialog {
                    DialogContent(
                        title = Strings.get(R.string.feature_chat_real_name_member),
                        items = labels,
                        limit = 1,
                        input = TextInput(hint = "1", text = "1", maxLength = 8),
                        buttons = listOf(
                            DialogButton(Strings.get(R.string.web_cancel)) { running.set(false) },
                            DialogButton(Strings.get(R.string.feature_chat_real_name_start), isMain = true) { chosen ->
                                val index = chosen.firstOrNull() ?: run { running.set(false); return@DialogButton ui.toast(R.string.notice_pick_member) }
                                val amount = typed.trim().toDoubleOrNull()?.takeIf { it > 0 } ?: run {
                                    running.set(false)
                                    return@DialogButton ui.toast(R.string.feature_chat_real_name_amount)
                                }
                                val id = members[index].id
                                run(group, id, amount, friends, members[index].name ?: members[index].nickname ?: id)
                            },
                        ),
                        onCancel = { running.set(false) },
                    )
                }
            }
        }
    }

    private fun FeatureScope.run(group: String, memberId: String, amount: Double, friends: List<Friend>, displayName: String) {
        background {
            try {
                val before = beforeTransfer(memberId, group)
                if (before == null) {
                    post { fail(R.string.feature_chat_real_name_error_before) }
                    return@background
                }
                val masked = before[4] ?: run {
                    post { fail(R.string.feature_chat_real_name_error_masked) }
                    return@background
                }
                val key = before[5] ?: run {
                    post { fail(R.string.feature_chat_real_name_error_key) }
                    return@background
                }
                val nickname = friends.firstOrNull { it.peer.id == memberId }?.let { it.name.ifEmpty { it.nickname } } ?: displayName
                val request = Request(memberId, group.takeIf { it.isNotBlank() }, masked, key, nickname, amount, System.currentTimeMillis().toString())
                val probe = placeOrder(request, null, null)
                if (probe == null) {
                    post { fail(R.string.feature_chat_real_name_error_probe) }
                    return@background
                }
                if (probe.optInt("need_checkname", 0) != 1) {
                    post { done(Strings.get(R.string.feature_chat_real_name_no_check)) }
                    return@background
                }
                val challenge = probe.optJSONObject("namemessage") ?: run {
                    post { fail(R.string.feature_chat_real_name_error_challenge) }
                    return@background
                }
                val sign = challenge.optString("checkname_sign").takeIf(String::isNotEmpty)
                    ?: run {
                        post { fail(R.string.feature_chat_real_name_error_challenge) }
                        return@background
                    }
                val shownName = challenge.optString("display_name")
                for (candidate in COMMON_SURNAMES) {
                    if (isClosed) return@background
                    val result = placeOrder(request, candidate, sign)
                    if (result == null) {
                        Thread.sleep(GUESS_DELAY_MS)
                        continue
                    }
                    when (val code = result.optString("retcode")) {
                        WRONG_NAME -> Thread.sleep(GUESS_DELAY_MS)
                        "", "0" -> {
                            saveName(memberId, candidate)
                            post {
                                done(Strings.get(R.string.feature_chat_real_name_found, memberId, candidate, shownName))
                                running.set(false)
                            }
                            return@background
                        }
                        else -> {
                            post { fail(Strings.get(R.string.feature_chat_real_name_paused, code)) }
                            return@background
                        }
                    }
                }
                post { fail(Strings.get(R.string.feature_chat_real_name_exhausted, COMMON_SURNAMES.size)) }
            } catch (_: Throwable) {
                post { fail(R.string.feature_chat_real_name_error_failed) }
            } finally {
                running.set(false)
            }
        }
    }

    private fun FeatureScope.fail(message: Int) {
        ui.toast(message)
    }

    private fun FeatureScope.fail(text: String) {
        ui.toast(text)
    }

    private fun FeatureScope.done(text: String) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_chat_real_name_title),
                text = text,
                buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
            )
        }
    }

    private fun FeatureScope.beforeTransfer(memberId: String, group: String?): Map<Int, String>? {
        val body = protobufFieldString(2, memberId) + if (group.isNullOrBlank()) ByteArray(0) else protobufFieldString(4, group)
        val result = caps.newCall(CgiSend, CgiSend.Request(BEFORE_TRANSFER_URI, BEFORE_TRANSFER_CGI, body)).execute()
        val answer = (result as? CapResult.Ok)?.value ?: return null
        if (answer.errType != 0 || answer.errCode != 0) return null
        return protobufStrings(answer.body)
    }

    private fun FeatureScope.placeOrder(request: Request, inputName: String?, checknameSign: String?): JSONObject? {
        val sceneClass = queries.clazz(RealNameQueries.TransferScene)
        val constructor = sceneClass.declaredConstructors.firstOrNull { it.parameterCount == 30 } ?: return null
        constructor.isAccessible = true
        val scene = constructor.newInstance(
            request.amount, "1", request.memberId, request.maskedName, 31, 2, "", 0, null, null, "", null, null, 14, "", "", null,
            request.nickname, request.maskedName, null, inputName, checknameSign, request.key, request.reserves, 0, "", 0,
            request.groupId ?: "", "", false,
        )
        val future = CompletableFuture<JSONObject?>()
        pending[scene] = future
        val field = queries.field(RealNameQueries.QueueInstance)
        val queue = field.get(null) ?: run { pending.remove(scene); return null }
        val enqueue = queries.method(RealNameQueries.QueueAdd)
        var enqueued = false
        val latch = CountDownLatch(1)
        main.post {
            try {
                enqueued = Members.invoke(enqueue, queue, scene, 0) as? Boolean ?: true
            } catch (_: Throwable) {
                enqueued = false
            } finally {
                latch.countDown()
            }
        }
        try {
            if (!latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS) || !enqueued) return null
            return future.get(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            return null
        } finally {
            pending.remove(scene)
        }
    }

    private val namesLock = Any()

    private fun FeatureScope.namesFile(): File = File(folder, "real_names.txt")

    private fun FeatureScope.storedNames(): Map<String, String> = synchronized(namesLock) {
        val file = namesFile()
        if (!file.isFile) return emptyMap()
        file.readLines().mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()
    }

    private fun FeatureScope.saveName(memberId: String, char: String) = synchronized(namesLock) {
        val all = storedNames() + (memberId to char)
        namesFile().writeText(all.entries.joinToString("\n") { "${it.key}\t${it.value}" })
    }
}

/** The common single-character Chinese family names, roughly in order of how many people have them. */
internal val COMMON_SURNAMES: List<String> =
    (
        "\u738b\u674e\u5f20\u5218\u9648\u6768\u9ec4\u8d75\u5434\u5468\u5f90\u5b59\u9a6c\u6731\u80e1\u90ed\u4f55\u9ad8\u6797\u7f57\u90d1\u6881\u8c22\u5b8b\u5510\u8bb8\u97e9\u51af\u9093\u66f9\u5f6d\u66fe" +
            "\u8427\u7530\u8463\u8881\u6f58\u4e8e\u848b\u8521\u4f59\u675c\u53f6\u7a0b\u82cf\u9b4f\u5415\u4e01\u4efb\u6c88\u59da\u5362\u59dc\u5d14\u949f\u8c2d\u9646\u6c6a\u8303\u91d1\u77f3\u5ed6\u8d3e\u590f" +
            "\u97e6\u4ed8\u65b9\u767d\u90b9\u5b5f\u718a\u79e6\u90b1\u6c5f\u5c39\u859b\u95eb\u6bb5\u96f7\u4faf\u9f99\u53f2\u9676\u9ece\u8d3a\u987e\u6bdb\u90dd\u9f9a\u90b5\u4e07\u94b1\u4e25\u8983\u6b66\u6234" +
            "\u83ab\u5b54\u5411\u6c64\u502a\u65bd\u5170\u535e\u8ba1\u962e\u77bf\u521d\u55bb\u90a2\u6734\u595a"
    ).map { it.toString() }

/** A protobuf field of wire type 2 (length-delimited) with a string value. */
internal fun protobufFieldString(field: Int, value: String): ByteArray {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val out = java.io.ByteArrayOutputStream()
    fun varint(n: Int) {
        var v = n
        while (v >= 0x80) {
            out.write((v and 0x7f) or 0x80)
            v = v ushr 7
        }
        out.write(v)
    }
    varint((field shl 3) or 2)
    varint(bytes.size)
    out.write(bytes)
    return out.toByteArray()
}

/** The string fields of a protobuf message by their numbers; other fields are skipped. Malformed input gives what was read before. */
internal fun protobufStrings(bytes: ByteArray): Map<Int, String> {
    val found = LinkedHashMap<Int, String>()
    var at = 0
    fun varint(): Long {
        var value = 0L
        var shift = 0
        while (at < bytes.size && shift < 64) {
            val b = bytes[at++].toInt() and 0xff
            value = value or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) return value
            shift += 7
        }
        return -1
    }
    while (at < bytes.size) {
        val tag = varint()
        if (tag < 0) break
        val field = (tag ushr 3).toInt()
        when ((tag and 7).toInt()) {
            0 -> if (varint() < 0) break
            1 -> at += 8
            2 -> {
                val length = varint()
                if (length < 0 || length > bytes.size - at) break
                val end = at + length.toInt()
                found[field] = bytes.decodeToString(at, end)
                at = end
            }
            5 -> at += 4
            else -> break
        }
    }
    return found
}
