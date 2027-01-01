package me.dartcv.nuke.feature.other

import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.protocol.CgiSend
import me.dartcv.nuke.capability.spec.protocol.ProtoDecode
import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Sends a hand-written request to WeChat's servers and shows the answer, and shows what process this is. For development only. */
@Feature(id = "other.developer_tools", category = Category.OTHER)
@Requires(capabilities = [CgiSend::class, ProtoDecode::class])
object DeveloperTools : FeatureEntry {
    val uri = stringOption(default = "/cgi-bin/micromsg-bin/getprofile", maxLength = 255)
    val cgi = intOption(default = 15, range = 1..100000)
    val body = stringOption(maxLength = 8_192)
    val send = actionOption()
    val info = actionOption()

    override fun FeatureScope.install() {
        onTap(send) {
            val bytes = parseHex(config[body]) ?: return@onTap ui.toast(R.string.feature_other_developer_tools_bad_hex)
            val request = CgiSend.Request(config[uri].trim(), config[cgi], bytes)
            background {
                val result = caps.newCall(CgiSend, request).execute()
                val text = when (result) {
                    is CapResult.Ok<*> -> describe(result.value as CgiSend.Response)
                    is CapResult.Err -> result.error.message
                    else -> ""
                }
                post { show(Strings.get(R.string.feature_other_developer_tools_response), text) }
            }
        }
        onTap(info) {
            val activity = ui.activity ?: return@onTap
            val rows = buildList {
                add(DetailRow("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"))
                add(DetailRow("ABIs", Build.SUPPORTED_ABIS.joinToString(", ")))
                add(DetailRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}"))
                add(DetailRow("Process", "${Process.myPid()} (uid ${Process.myUid()})"))
                runCatching {
                    @Suppress("DEPRECATION") // longVersionCode needs API 28 and the PackageInfoFlags overload API 33; minSdk is 27.
                    val version = activity.packageManager.getPackageInfo(activity.packageName, 0).run { "$versionName ($versionCode)" }
                    add(DetailRow("Package", activity.packageName))
                    add(DetailRow("Version", version))
                }
            }
            show(Strings.get(R.string.feature_other_developer_tools_info), rows)
        }
    }

    private fun FeatureScope.show(title: String, rows: List<DetailRow>) {
        ui.dialog {
            DialogContent(
                title = title,
                sections = listOf(DetailSection("", rows)),
                buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
            )
        }
    }

    private fun FeatureScope.show(title: String, text: String) = show(title, listOf(DetailRow("", text)))

    private fun FeatureScope.describe(answer: CgiSend.Response): String {
        val head = "errType=${answer.errType} errCode=${answer.errCode}${answer.errMsg?.let { " errMsg=$it" }.orEmpty()}"
        if (answer.body.isEmpty()) return head
        val decoded = caps.newCall(ProtoDecode, ProtoDecode.Request(answer.body, ProtoDecode.Mode.LENIENT)).execute()
        val bodyText = when (decoded) {
            is CapResult.Ok<*> -> decoded.value.toString()
            is CapResult.Err -> "(${answer.body.size} bytes) " + answer.body.take(128).joinToString("") { "%02x".format(it) }
            else -> ""
        }
        return "$head\n$bodyText"
    }
}

/** Reads hex with optional spaces; null when it is not even and has another character. */
internal fun parseHex(text: String): ByteArray? {
    val clean = text.filterNot(Char::isWhitespace)
    if (clean.length % 2 != 0) return null
    if (clean.any { Character.digit(it, 16) < 0 }) return null
    return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
