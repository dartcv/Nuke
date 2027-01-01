package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MiniAppQueries
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NoAdsTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        val answers = ArrayList<Pair<Int, String>>()

        fun splashAds(): Boolean = true
        fun invoke(name: String, arguments: String?, hidden: String?, callback: Int, other: Boolean, engine: Any?, thread: Int): String = ""
        fun answer(callback: Int, text: String, engine: Any?) = Unit.also { answers += callback to text }
    }

    private val methods = Host::class.java.declaredMethods.associateBy { it.name }
    private val host = Host()
    private val scope = FakeScope(
        mapOf(
            MiniAppQueries.SplashAds to methods.getValue("splashAds"),
            MiniAppQueries.Invoke to methods.getValue("invoke"),
            MiniAppQueries.Answer to methods.getValue("answer"),
        ),
    ).install(NoAds)

    private fun request(place: String, name: String = "webapi_getadvert") =
        JSONObject().put("data", JSONObject().put("api_name", name).put("data", JSONObject().put("pos_id", place))).toString()

    private fun call(arguments: String?, name: String = "operateWXData") =
        scope.call(methods.getValue("invoke"), name, arguments, "", 7, false, null, -1, receiver = host) { "asked" }

    private val banner = request("8040321819858439")
    private val video = request("7090665964306299")

    @Test fun adsOfPagesAreAnsweredWithNone() {
        assertEquals("", call(banner))
        val (callback, text) = host.answers.single()
        assertEquals(7, callback)
        val data = JSONObject(JSONObject(JSONObject(text).getString("data")).getString("data"))
        assertEquals(0, data.getInt("advertisement_num"))
    }

    @Test fun otherCallsGoOn() {
        val others = listOf(request("1030436212907001"), request("4101952574125419"), request("", "webapi_getuserinfo"), "webapi_getadvert", null)
        others.forEach { assertEquals("asked", call(it)) }
        assertEquals("asked", call(banner, name = "request"))
        assertEquals(0, host.answers.size)
    }

    @Test fun eachKindCanStay() {
        scope.change(NoAds.kinds, setOf(NoAds.Kind.VIDEO))
        assertEquals("asked", call(banner))
        assertEquals("", call(video))
        assertEquals(true, scope.call(methods.getValue("splashAds")) { true })
        scope.change(NoAds.kinds, setOf(NoAds.Kind.SPLASH, NoAds.Kind.PAGE))
        assertEquals("asked", call(video))
        assertEquals(false, scope.call(methods.getValue("splashAds")) { true })
    }
}
