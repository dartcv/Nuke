package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject

/** The page of a red packet tells what is left of it and when to the second each share was taken. */
@Feature(id = "payment.red_packet_details", category = Category.PAYMENT, hotToggle = true)
@Requires(queries = [PaymentQueries.RedPacketDetails::class, PaymentQueries.RedPacketTime::class])
object RedPacketDetails : FeatureEntry {
    /** Earlier times are those of records without one, for which WeChat writes nothing. */
    private const val FIRST_MS = 3_600_000L

    override fun FeatureScope.install() {
        before(PaymentQueries.RedPacketDetails) { (args[0] as JSONObject?)?.let(::addRest) }
        before(PaymentQueries.RedPacketTime) {
            val time = args[1] as Long
            if (time >= FIRST_MS) returnEarly(dateText(time, "MM-dd HH:mm:ss"))
        }
    }

    /** Into the line above the list. WeChat's server tells the amounts only to some, and a packet for one person needs no such line. */
    internal fun addRest(answer: JSONObject) {
        val total = answer.optInt("totalNum")
        if (total <= 1) return
        val amount = answer.optLong("totalAmount")
        val taken = answer.optLong("recAmount")
        val rest = Strings.get(R.string.payment_red_packet_details_count, answer.optInt("recNum"), total) +
            if (amount > 0) Strings.get(R.string.payment_red_packet_details_amount, yuan(taken), yuan(amount), yuan(amount - taken)) else ""
        answer.put("headTitle", listOf(answer.optString("headTitle"), rest).filter(String::isNotEmpty).joinToString("\n"))
    }
}
