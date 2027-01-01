package me.dartcv.nuke.feature.channels

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChannelsQueries
import me.dartcv.nuke.query.defs.WebQueries
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.lang.reflect.Method

@Suppress("unused", "UNUSED_PARAMETER", "FunctionName")
class ChannelsTest {
    private class Comment(val id: Int, private val type: Int, private vararg val replies: Comment) {
        private val below = replies.toMutableList()

        fun getComment_type() = type
        fun getLevelTwoComment(): MutableList<Comment> = below
    }

    private class Comments(vararg comments: Comment) {
        val all = comments.toMutableList()

        fun getList(place: Int): MutableList<Comment> = if (place == 1) all else mutableListOf()
    }

    private class Input {
        var limit = 0
        var lines = 0

        fun setCommentTextLimit(value: Int) = Unit.also { limit = value }
        fun setCommentTextLineLimit(value: Int) = Unit.also { lines = value }
    }

    private class Answer(@JvmField var problem: String?, @JvmField var text: String?)
    private class Result(@JvmField val code: Int, @JvmField val message: String?, @JvmField val answer: Answer?)
    private class Page(@JvmField var box: String?, @JvmField var title: String?)
    private class Request(private val address: String) {
        fun getUrl(): Any = address
    }

    class Response(val type: String, val encoding: String, val content: InputStream)

    private class Conversation(@JvmField val field_username: String)

    private class Host {
        fun comments(type: Int, code: Int, message: String, answer: Any?, request: Any?) = Unit
        fun moreComments(type: Int, code: Int, message: String, answer: Any?, request: Any?) = Unit
        fun limits() = Unit
        fun answered(result: Result) = Unit
        fun load(view: Any?, request: Any?, more: Any?): Response? = null
        fun open(): Boolean = true
        fun list() = Unit
        fun mark(conversation: Any?): Int = 1
    }

    private fun method(name: String): Method = Host::class.java.declaredMethods.single { it.name == name }

    private val comments = FakeScope(
        mapOf(
            ChannelsQueries.Comments to method("comments"),
            ChannelsQueries.MoreComments to method("moreComments"),
            ChannelsQueries.CommentLimits to method("limits"),
        ),
    ).install(NoCommentAds)

    @Test fun adsLeaveTheComments() {
        for (name in listOf("comments", "moreComments")) {
            val answer = Comments(Comment(1, 0, Comment(2, 1), Comment(3, 0)), Comment(4, 1), Comment(5, 0))
            comments.call(method(name), 0, 0, "", answer, null) {}
            assertEquals(listOf(1, 5), answer.all.map { it.id })
            assertEquals(listOf(3), answer.all[0].getLevelTwoComment().map { it.id })
        }
    }

    @Test fun commentsAreOnlyLongerWhenTheUserWants() {
        val input = Input()
        comments.call(method("limits"), receiver = input) {}
        assertEquals(0, input.limit)
        comments.change(NoCommentAds.longComments, true)
        comments.call(method("limits"), receiver = input) {}
        assertTrue(input.limit > 100_000 && input.lines > 1000)
    }

    private fun articles() =
        FakeScope(mapOf(WebQueries.PageRequest to method("load"), ChannelsQueries.ArticleAnswer to method("answered"))).install(NoArticleAds)

    @Test fun theAdServerHasNothingForArticles() {
        val scope = articles()
        fun load(address: String) = scope.call(method("load"), null, Request(address), null) as Response?
        val answer = JSONObject(load("https://mp.weixin.qq.com/mp/getappmsgad?f=json&mid=1")!!.content.reader().readText())
        assertEquals(0, answer.getInt("advertisement_num"))
        assertNull(load("https://mp.weixin.qq.com/mp/getappmsgext?f=json"))
        assertNull(load("https://example.com/?next=https://mp.weixin.qq.com/mp/getappmsgad"))
    }

    @Test fun articlesGetAnswersWithoutAds() {
        val scope = articles()
        val answer = Answer(null, """{"ret":0,"advertisement_num":2,"advertisement_info":[{"a":1}],"stat":{"read":5,"ad_slot_data":"x"}}""")
        scope.call(method("answered"), Result(0, "ok", answer)) {}
        val left = JSONObject(answer.text!!)
        assertEquals(0, left.getInt("advertisement_num"))
        assertEquals(0, left.getJSONArray("advertisement_info").length())
        assertEquals(5, left.getJSONObject("stat").getInt("read"))
        assertEquals("", left.getJSONObject("stat").getString("ad_slot_data"))
        scope.call(method("answered"), Result(1, "no network", null)) {}
    }

    @Test fun answersWithoutAdsStayAsTheyAre() {
        assertNull(NoArticleAds.withoutAds("""{"read_num":5}"""))
        assertNull(NoArticleAds.withoutAds("""advertisement: not JSON "advertisement_info""""))
        val nested = JSONObject().put("data", """{"advertisement_info":[1],"b":2}""").toString()
        val inner = JSONObject(JSONObject(NoArticleAds.withoutAds(nested)!!).getString("data"))
        assertEquals(0, inner.getJSONArray("advertisement_info").length())
        assertEquals(2, inner.getInt("b"))
    }

    @Test fun theListShowsTheOtherBox() {
        val page = Page("service_officialaccounts", "Accounts")
        OldAccountList.showBox(page)
        assertEquals("officialaccounts", page.box)
        assertEquals("Accounts", page.title)
    }

    @Test fun theDotGoesForTheAccountsAlone() {
        val scope = FakeScope(
            mapOf(
                ChannelsQueries.OpenAccounts to listOf(method("open")),
                ChannelsQueries.AccountList to method("list"),
                ChannelsQueries.UnreadMark to method("mark"),
            ),
        ).install(OldAccountList)
        fun mark(id: String) = scope.call(method("mark"), Conversation(id)) { 1 }
        assertEquals(1, mark("officialaccounts"))
        scope.change(OldAccountList.hideUnread, true)
        assertEquals(0, mark("officialaccounts"))
        assertEquals(1, mark("someone"))
        assertEquals(0, scope.call(method("mark"), null) { 0 })
    }

    @Test fun articlesAreTold() {
        assertTrue(MultiWindow.isArticle(".ui.timeline.preload.ui.TmplWebViewMMUI", null))
        assertTrue(MultiWindow.isArticle(".ui.tools.WebViewUI", "https://mp.weixin.qq.com/s/abc"))
        assertTrue(MultiWindow.isArticle(".ui.tools.WebViewUI", "http://mp.weixin.qq.com/s?__biz=1"))
        assertFalse(MultiWindow.isArticle(".ui.tools.WebViewUI", "https://mp.weixin.qq.com/mp/profile_ext"))
        assertFalse(MultiWindow.isArticle(".ui.tools.WebViewUI", null))
        assertFalse(MultiWindow.isArticle(".ui.SettingsUI", "https://mp.weixin.qq.com/s/abc"))
    }
}
