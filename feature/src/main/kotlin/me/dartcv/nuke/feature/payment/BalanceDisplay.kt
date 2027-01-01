package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.StringOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Draws other amounts in place of the user's balances. WeChat's own records and everything it sends keep the true ones. */
@Feature(id = "payment.balance_display", category = Category.PAYMENT, hotToggle = true)
@Requires(
    queries = [
        PaymentQueries.ServicesBalance::class, PaymentQueries.WalletRow::class, PaymentQueries.PayLabel::class,
        PaymentQueries.PayRichText::class,
    ],
)
object BalanceDisplay : FeatureEntry {
    val balance = stringOption(maxLength = 20)
    val fund = stringOption(maxLength = 20)

    private const val BALANCE_ROW = "balance_cell"
    private const val FUND_ROW = "lqt_cell"

    /**
     * A way to pay with what is left there, as "零钱(剩余¥1.00)" or "Mini Fund (Balance: ¥1.00)". Only with the brackets, so that no amount
     * that is being paid ever looks different. The words are WeChat's, to be recognised and never shown.
     */
    private val WAY_TO_PAY = Regex("""^\s*(?:(零钱通|零錢通|Mini Fund)|零钱|零錢|Balance)\s*[(（][^\d()（）¥￥]*[¥￥]?\s*(\d[\d.,]*)[^\d()（）]*[)）]""") // i18n-ignore

    override fun FeatureScope.install() {
        before(PaymentQueries.ServicesBalance) { shown(balance)?.let { args[0] = it } }
        before(PaymentQueries.WalletRow) {
            if (args[3] == null) return@before
            val ids = args[0]!!.javaClass.declaredFields.filter { it.type == String::class.java }.map { it.isAccessible = true; it.get(args[0]) }
            val amount = if (BALANCE_ROW in ids) shown(balance) else if (FUND_ROW in ids) shown(fund) else null
            if (amount != null) args[3] = "¥$amount"
        }
        for (text in listOf(PaymentQueries.PayLabel, PaymentQueries.PayRichText)) {
            before(text) { (args[0] as? String)?.let { args[0] = withShown(it, shown(balance), shown(fund)) } }
        }
    }

    private fun FeatureScope.shown(option: StringOption): String? = config[option].trim().ifEmpty { null }

    /** [text] with the amount to show, or as it is when it names no balance or there is nothing to show for it. */
    internal fun withShown(text: String, balance: String?, fund: String?): String {
        val match = WAY_TO_PAY.find(text) ?: return text
        val amount = (if (match.groups[1] != null) fund else balance) ?: return text
        return text.replaceRange(match.groups[2]!!.range, amount)
    }
}
