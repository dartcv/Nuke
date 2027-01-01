package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.protocol.CgiSend
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Sends the server's request that empties the user's own profile: region, sex and the other fields that WeChat lets the
 * user fill in. The user may set new ones afterwards; nothing is removed from the account for good.
 */
@Feature(id = "contacts.clear_profile", category = Category.CONTACTS, hotToggle = true)
@Requires(capabilities = [CgiSend::class])
object ClearProfile : FeatureEntry {
    val clear = actionOption()

    /** The oplog request with the default "modify profile" payload, as WeChat builds it when its own page empties the profile. */
    private const val REQUEST =
        "0a67080112630801125f085b125b08800112020a001a020a0020002a020a0032020a00" +
            "380040004a0050005a0062006a007001800100880100980100a00100a80100b00100" +
            "b80100c20100c80100da0100e20100e80100f00100f80100880200900200a00200b20200"

    override fun FeatureScope.install() = onTap(clear) {
        confirm(
            Strings.get(R.string.feature_contacts_clear_profile_title),
            Strings.get(R.string.feature_contacts_clear_profile_confirm),
        ) {
            background {
                val request = CgiSend.Request("/cgi-bin/micromsg-bin/oplog", 681, REQUEST.hex())
                val result = caps.newCall(CgiSend, request).execute()
                post { show(result) }
            }
        }
    }

    private fun FeatureScope.show(result: CapResult<CgiSend.Response>) {
        val text = when (result) {
            is CapResult.Ok -> {
                val ret = retOf(result.value.body)
                Strings.get(R.string.feature_contacts_clear_profile_done, ret?.toString() ?: "?")
            }
            is CapResult.Err -> result.error.message
        }
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_contacts_clear_profile_title),
                text = text,
                buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
            )
        }
    }

    private fun String.hex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** The first varint field, which is the server's retcode; null when the answer has none. */
    internal fun retOf(bytes: ByteArray): Int? {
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
            if (tag < 0) return null
            val field = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> {
                    val value = varint()
                    if (field == 1) return value.toInt()
                }
                1 -> at += 8
                2 -> at += varint().toInt().coerceAtLeast(0)
                5 -> at += 4
                else -> return null
            }
        }
        return null
    }
}
