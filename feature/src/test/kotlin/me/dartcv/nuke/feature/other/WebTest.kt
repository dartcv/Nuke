package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.WebQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Method

@Suppress("unused", "UNUSED_PARAMETER")
class WebTest {
    private class Answer(@JvmField var address: String?, @JvmField val title: String?)
    private class Change(@JvmField val request: Int, @JvmField val data: Any?)

    private class Host {
        fun answered(loader: Any, asked: String, reason: Int, type: Int, code: Int, message: String?, answer: Any?, listener: Any?) = Unit
        fun create(state: Any?) = Unit
        fun button(shown: Boolean) = Unit
        fun buttonOf(place: Int, shown: Boolean) = Unit
        fun change() = Unit
    }

    private fun method(name: String): Method = Host::class.java.declaredMethods.single { it.name == name }

    private val inside = OpenLinksOutside.inside.default

    @Test fun linksGoOutsideButForTheDomainsThatStay() {
        for (address in listOf("https://example.com/a?b=qq.com", "HTTP://Example.com", "https://notqq.com/", "https://qq.com.example.com/", "https://qq.com@example.com/")) {
            assertTrue(address, OpenLinksOutside.goesOutside(address, inside))
        }
        for (address in listOf("https://mp.weixin.qq.com/s/abc", "https://qq.com", "https://pay.wechatpay.cn:443/x", "weixin://dl", "file:///sdcard/a.html", "")) {
            assertFalse(address, OpenLinksOutside.goesOutside(address, inside))
        }
    }

    @Test fun theUserChoosesWhatStays() {
        assertTrue(OpenLinksOutside.goesOutside("https://mp.weixin.qq.com/", " "))
        assertFalse(OpenLinksOutside.goesOutside("https://a.example.com/", "*.example.com\uFF0COther.org"))
        assertFalse(OpenLinksOutside.goesOutside("https://other.org/", "*.example.com\uFF0COther.org"))
    }

    private fun addressAfter(asked: String, answered: String): String? {
        val scope = FakeScope(mapOf(WebQueries.PageAnswer to method("answered"))).install(NoWebWarnings)
        val answer = Answer(answered, "title")
        scope.call(method("answered"), Any(), asked, 1, 0, 0, "", answer, null) {}
        assertEquals("title", answer.title)
        return answer.address
    }

    @Test fun thePageTakesThePlaceOfTheWarning() {
        val page = "https://example.com/"
        val warning = "https://weixin110.qq.com/cgi-bin/mmspamsupport-bin/newredirectconfirmcgi?main_type=2&url=x"
        assertEquals(page, addressAfter(page, warning))
        assertEquals("$page?key=1", addressAfter(page, "$page?key=1"))
        assertEquals(warning, addressAfter(warning, warning))
        val report = "https://weixin110.qq.com/security/readtemplate?t=weixin_report"
        assertEquals(report, addressAfter(page, report))
    }

    @Test fun pagesCannotHideTheMenu() {
        val scope = FakeScope(
            mapOf(
                WebQueries.Create to method("create"),
                WebQueries.ShowMenuButton to method("button"),
                WebQueries.ShowMenuButtonOf to method("buttonOf"),
                WebQueries.ChangeMenu to method("change"),
            ),
        ).install(AllWebMenu)
        fun changed(request: Int): Boolean {
            var changed = false
            scope.call(method("change"), receiver = Change(request, null)) { changed = true }
            return changed
        }
        assertEquals(listOf(false, true, false, true), listOf(3001, 3002, 3003, 3004).map(::changed))
    }
}
