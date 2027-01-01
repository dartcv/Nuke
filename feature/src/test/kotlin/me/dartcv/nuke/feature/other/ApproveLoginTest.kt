package me.dartcv.nuke.feature.other

import org.junit.Assert.assertEquals
import org.junit.Test

class ApproveLoginTest {
    private val url = "http://weixin.qq.com/x/abc"

    @Test fun aPlainRequestIsAllowed() = assertEquals(true, ApproveLogin.isPlain(type = 0, url = url, warning = "", agreement = false))

    @Test fun theUserDecidesWhereThereIsMoreToSay() {
        assertEquals("over", false, ApproveLogin.isPlain(-1, url, null, false))
        assertEquals("scan again", false, ApproveLogin.isPlain(-2, url, null, false))
        assertEquals("not a login", false, ApproveLogin.isPlain(0, null, null, false))
        assertEquals("WeChat warns", false, ApproveLogin.isPlain(0, url, "https://weixin110.qq.com", false))
        assertEquals("terms", false, ApproveLogin.isPlain(0, url, null, true))
    }
}
