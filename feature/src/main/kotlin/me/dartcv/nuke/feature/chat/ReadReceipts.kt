package me.dartcv.nuke.feature.chat

import android.app.Activity
import android.view.View
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.SendApp
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.feature.common.fetchText
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONArray
import org.json.JSONObject

internal data class ReceiptRecord(val id: String, val wxId: String, val endpoint: String, val createdAt: Long)

/** A message registered with a read-receipt server. The server counts distinct visitors of its pixel URL. */
@Feature(id = "chat.read_receipts", category = Category.CHAT)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatInputQueries.Editor::class, ChatInputQueries.SetText::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class, ChatScreenQueries.BindRow::class,
        ChatScreenQueries.RowMessage::class,
    ],
    capabilities = [GetAccount::class, SendApp::class],
)
object ReadReceipts : FeatureEntry {
    val server = stringOption(maxLength = 2_048)
    val interval = intOption(default = 5, range = 2..60)

    private val records = ConcurrentHashMap<String, ReceiptRecord>()
    private val counts = ConcurrentHashMap<String, Int>()
    private val polledAt = ConcurrentHashMap<String, Long>()
    private val active = ConcurrentHashMap<String, Long>()

    private val pixelRegex = Regex("""/pixel\?wxId=([^&"<\s]+)(?:&amp;|&)id=([0-9a-fA-F]+)""")
    private val dateFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun FeatureScope.install() {
        loadRecords()
        onHoldWritten(R.string.menu_read_receipt) { activity, peer ->
            val endpoint = normalizeEndpoint(config[server]) ?: return@onHoldWritten ui.toast(R.string.feature_chat_read_receipts_no_server)
            val editor = queries.method(ChatInputQueries.Editor)
            val bar = activity.window.decorView.shown(editor.declaringClass) ?: return@onHoldWritten
            val text = written(bar)
            if (text.isBlank()) return@onHoldWritten ui.toast(R.string.feature_chat_read_receipts_empty)
            val created = System.currentTimeMillis()
            background {
                val told = send(endpoint, peer, text, created)
                post {
                    if (told == R.string.feature_chat_read_receipts_sent && bar.isShown && written(bar) == text) Members.invoke(queries.method(ChatInputQueries.SetText), bar, "")
                    ui.toast(told)
                }
            }
        }
        watchRows(ADDITION_PRIORITY) { row ->
            val match = pixelRegex.find(row.message.content) ?: return@watchRows
            val id = match.groupValues[2]
            val record = records[id] ?: return@watchRows
            val time = row.time ?: return@watchRows
            active[id] = System.currentTimeMillis()
            val base = time.text?.toString()?.takeIf { it.isNotBlank() } ?: dateText(row.message.createTime, "HH:mm")
            val count = counts[id]
            time.text = if (count == null) base else "$base · ${Strings.get(R.string.feature_chat_read_receipts_count, count)}"
            time.visibility = View.VISIBLE
            pollIfStale(record)
        }
        tick()
        onClose { active.clear() }
    }

    /** Registers the message and sends it; what became of that, as a string for the user. Waits for both servers. */
    internal fun FeatureScope.send(endpoint: String, peer: Peer, text: String, created: Long): Int {
        val wxId = accountNow() ?: return R.string.feature_chat_read_receipts_no_account
        val id = receiptId(wxId, text, created)
        val registration = JSONObject().put("wxId", wxId).put("content", text).put("createTime", created)
        if (runCatching { fetchText("$endpoint/register", 4_096, 10_000, body = registration.toString()) }.isFailure) {
            return R.string.feature_chat_read_receipts_register_failed
        }
        val xml = receiptXml(text, "$endpoint/pixel?wxId=${encode(wxId)}&amp;id=$id")
        val sent = caps.newCall(SendApp, SendApp.Request(peer, xml)).execute()
        if (sent is CapResult.Err && !sent.error.isUncertain) return R.string.feature_chat_read_receipts_send_failed
        // Without an answer, too: WeChat may send the message later.
        records[id] = ReceiptRecord(id, wxId, endpoint, created)
        saveRecords()
        return if (sent is CapResult.Ok) R.string.feature_chat_read_receipts_sent else R.string.feature_chat_read_receipts_send_failed
    }

    private fun FeatureScope.written(bar: View): String =
        (Members.invoke(queries.method(ChatInputQueries.Editor), bar)?.let { Members.call(it, "getText") } ?: "").toString()

    private fun FeatureScope.pollIfStale(record: ReceiptRecord) {
        val now = System.currentTimeMillis()
        val last = polledAt[record.id] ?: 0L
        if (now - last < config[interval] * 1_000L) return
        polledAt[record.id] = now
        background {
            val count = fetchCount(record) ?: return@background
            if (counts.put(record.id, count) != count) post { refillRows() }
        }
    }

    private fun FeatureScope.tick() {
        post(config[interval] * 1_000L) {
            if (isClosed) return@post
            val now = System.currentTimeMillis()
            active.entries.removeIf { now - it.value > 30_000L }
            val due = active.keys.mapNotNull(records::get).filter { now - (polledAt[it.id] ?: 0L) >= config[interval] * 1_000L }
            if (due.isNotEmpty()) background {
                var changed = false
                for (record in due) {
                    polledAt[record.id] = now
                    val count = fetchCount(record) ?: continue
                    if (counts.put(record.id, count) != count) changed = true
                }
                if (changed) post { refillRows() }
            }
            tick()
        }
    }

    private fun fetchCount(record: ReceiptRecord): Int? = runCatching {
        val url = "${record.endpoint}/count?wxId=${encode(record.wxId)}&id=${record.id}"
        val text = fetchText(url, 4_096, 8_000)
        JSONObject(text).optInt("count", -1).takeIf { it >= 0 }
    }.getOrNull()

    private fun FeatureScope.recordsFile(): File = File(folder, "receipts.json")

    private fun FeatureScope.loadRecords() {
        synchronized(records) {
            val file = recordsFile()
            if (!file.isFile) return@synchronized
            runCatching {
                val array = JSONArray(file.readText())
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id", "")
                    val wxId = item.optString("wxId", "")
                    val endpoint = item.optString("endpoint", "")
                    val created = item.optLong("createdAt", 0L)
                    if (id.isNotEmpty() && wxId.isNotEmpty() && endpoint.isNotEmpty() && created > 0) {
                        records[id] = ReceiptRecord(id, wxId, endpoint, created)
                    }
                }
            }
        }
    }

    private fun FeatureScope.saveRecords() {
        synchronized(records) {
            val array = JSONArray()
            for (record in records.values) {
                array.put(JSONObject().put("id", record.id).put("wxId", record.wxId).put("endpoint", record.endpoint).put("createdAt", record.createdAt))
            }
            runCatching { recordsFile().writeText(array.toString()) }
        }
    }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    private fun receiptXml(text: String, pixelUrl: String): String {
        val escaped = xmlEscape(text)
        val unsupported = "\u5f53\u524d\u7248\u672c\u4e0d\u652f\u6301\u5c55\u793a\u8be5\u5185\u5bb9\uff0c\u8bf7\u5347\u7ea7\u81f3\u6700\u65b0\u7248\u672c\u3002"
        return """
<msg>
  <appmsg appid="" sdkver="0">
    <title>$escaped</title>
    <action>view</action>
    <type>57</type>
    <refermsg>
      <type>49</type>
      <svrid>3081795456970157299</svrid>
      <fromusr>wxid_</fromusr>
      <chatusr>wxid_</chatusr>
      <displayname> </displayname>
      <msgsource>&lt;msgsource&gt;&lt;alnode&gt;&lt;fr&gt;2&lt;/fr&gt;&lt;/alnode&gt;&lt;sec_msg_node&gt;&lt;/sec_msg_node&gt;&lt;/msgsource&gt;</msgsource>
      <content>&lt;msg&gt;&lt;appmsg&#x20;appid=&quot;&quot;&#x20;sdkver=&quot;0&quot;&gt;&lt;title&gt;${unsupported}&lt;/title&gt;&lt;action&gt;view&lt;/action&gt;&lt;type&gt;51&lt;/type&gt;&lt;url&gt;https://support.weixin.qq.com/security/readtemplate?t=w_security_center_website/upgrade&lt;/url&gt;&lt;finderFeed&gt;&lt;objectId&gt;14667626555619936481&lt;/objectId&gt;&lt;objectNonceId&gt;8625307247096037618_0_12_2_1_1748600110424042_f7dd7f2e-3d3e-11f0-adb0-43719c7e1fc7&lt;/objectNonceId&gt;&lt;feedType&gt;4&lt;/feedType&gt;&lt;username&gt;v2_060000231003b20faec8cae38d1ac4d6c800e435b077830e54ceb941efb42210f69f736d359b@finder&lt;/username&gt;&lt;desc&gt;(&#x20;*`꒳´&#x20;*&#x20; )&lt;/desc&gt;&lt;mediaCount&gt;1&lt;/mediaCount&gt;&lt;mediaList&gt;&lt;media&gt;&lt;mediaType&gt;4&lt;/mediaType&gt;&lt;thumbUrl&gt;&lt;![CDATA[$pixelUrl]]&gt;&lt;/thumbUrl&gt;&lt;coverUrl&gt;&lt;![CDATA[$pixelUrl]]&gt;&lt;/coverUrl&gt;&lt;width&gt;1080.0&lt;/width&gt;&lt;height&gt;1920.0&lt;/height&gt;&lt;videoPlayDuration&gt;8&lt;/videoPlayDuration&gt;&lt;/media&gt;&lt;/mediaList&gt;&lt;/finderFeed&gt;&lt;/appmsg&gt;&lt;/msg&gt;</content>
      <createtime>${System.currentTimeMillis() / 1000}</createtime>
    </refermsg>
  </appmsg>
</msg>
        """.trimIndent()
    }
}

private fun xmlEscape(text: String): String = buildString(text.length) {
    for (ch in text) when (ch) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&apos;")
        else -> append(ch)
    }
}

/** Keeps only an http or https base address without user information, query or fragment. */
internal fun normalizeEndpoint(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (uri.rawUserInfo != null || uri.host.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null
    return trimmed.trimEnd('/')
}

/** The id of a tracked message: SHA-256 over the sender, a zero byte, the text, a zero byte, and the creation time. */
internal fun receiptId(wxId: String, content: String, createTime: Long): String {
    val md = MessageDigest.getInstance("SHA-256")
    md.update(wxId.toByteArray(Charsets.UTF_8))
    md.update(0)
    md.update(content.toByteArray(Charsets.UTF_8))
    md.update(0)
    md.update(createTime.toString().toByteArray(Charsets.UTF_8))
    return md.digest().joinToString("") { "%02x".format(it) }
}
