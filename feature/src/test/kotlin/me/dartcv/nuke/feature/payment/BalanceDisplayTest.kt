package me.dartcv.nuke.feature.payment

import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceDisplayTest {
    private fun shown(text: String, balance: String? = "8.88", fund: String? = "***") = BalanceDisplay.withShown(text, balance, fund)

    @Test fun changesWhatIsLeftInAWayToPay() {
        assertEquals("零钱(剩余¥8.88)", shown("零钱(剩余¥1,234.50)"))
        assertEquals("零錢（剩餘￥8.88）", shown("零錢（剩餘￥0.00）"))
        assertEquals("零钱通(剩余¥***)", shown("零钱通(剩余¥3.00)"))
        assertEquals("Mini Fund (Balance: ¥***)", shown("Mini Fund (Balance: ¥3.00)"))
        assertEquals("Balance (Balance: ¥8.88)", shown("Balance (Balance: ¥3.00)"))
    }

    @Test fun leavesEverythingElse() {
        for (text in listOf("¥1.00", "零钱支付¥1.00", "零钱", "零钱(余额不足)", "招商银行(1234)", "转账(剩余¥1.00)")) assertEquals(text, shown(text))
        assertEquals("零钱(剩余¥1.00)", shown("零钱(剩余¥1.00)", balance = null))
        assertEquals("零钱通(剩余¥1.00)", shown("零钱通(剩余¥1.00)", fund = null))
    }
}
