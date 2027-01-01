package me.dartcv.nuke.feature.payment

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * A red packet for a friend becomes one with several shares, as in groups, which its sender may open, too: WeChat's server never lets
 * the sender open one for a single person. The user still chooses the amount and pays as ever.
 */
@Feature(id = "payment.own_red_packets", category = Category.PAYMENT, hotToggle = true)
@Requires(queries = [PaymentQueries.SendRedPacketPage::class])
object OwnRedPackets : FeatureEntry {
    private const val TYPE = "key_type"
    private const val ONE_FRIEND = 0
    private const val SEVERAL = 1

    override fun FeatureScope.install() {
        before(PaymentQueries.SendRedPacketPage) {
            val intent = (receiver as Activity).intent
            if (intent.getIntExtra(TYPE, SEVERAL) == ONE_FRIEND) intent.putExtra(TYPE, SEVERAL)
        }
    }
}
