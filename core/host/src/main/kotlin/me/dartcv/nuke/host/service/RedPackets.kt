package me.dartcv.nuke.host.service

import org.json.JSONObject
import java.net.URLDecoder

/** Where the message of a red packet leads; [id] is how WeChat Pay knows it. */
class RedPacketLink private constructor(val url: String, val id: String) {
    val channel: Int get() = url.parameter("channelid").toIntOrNull() ?: 1

    companion object {
        private const val ORDINARY = "wxpay://c2cbizmessagehandler/hongbao/receivehongbao"

        /** Null for other than those of chats: the red packets of companies, of Hong Kong and of games have other pages with other requests. */
        fun of(url: String): RedPacketLink? =
            if (url.startsWith(ORDINARY)) url.parameter("sendid").ifEmpty { null }?.let { RedPacketLink(url, it) } else null

        /** From the query of an address; empty when it is not there. */
        private fun String.parameter(name: String): String =
            substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }?.let { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.orEmpty()
    }
}

/** What WeChat Pay says about a red packet, both when it is asked and when it opens one. */
class RedPacketAnswer(private val json: JSONObject) {
    /** Opens it; empty when it cannot be opened. */
    val ticket: String get() = json.optString("timingIdentifier")

    /** What the user got, in fen. */
    val amount: Long get() = json.optLong("amount")

    /** What WeChat shows to the user about it; may be empty. */
    val words: String get() = json.optString("statusMess")

    /** By the user, also when that was just now. */
    val wasTaken: Boolean get() = json.optInt("receiveStatus") == 2
    val isForOthers: Boolean get() = json.optInt("receiveStatus") == 1
    val isEmpty: Boolean get() = json.optInt("hbStatus") == 4
    val isExpired: Boolean get() = json.optInt("hbStatus") == 5
}

/**
 * Whether WeChat Pay's server has seen a request for certain that ended with this [kind] of error, as WeChat counts them: none, one of
 * the server's, or one that only its payment requests have. Otherwise nobody knows what it did.
 */
fun isAnsweredByPay(kind: Int): Boolean = kind == 0 || kind == 4 || kind == 1000
