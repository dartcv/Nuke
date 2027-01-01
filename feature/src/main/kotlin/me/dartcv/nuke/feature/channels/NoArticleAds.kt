package me.dartcv.nuke.feature.channels

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChannelsQueries
import me.dartcv.nuke.query.defs.WebQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.InputStream

/**
 * Articles get no ads: what they load from the ad server is answered with none, and what the server answers to them through WeChat
 * reaches them without. Articles open in the main process or in the one for web pages.
 */
@Feature(id = "channels.no_article_ads", category = Category.CHANNELS, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.OTHER])
@Requires(queries = [WebQueries.PageRequest::class, ChannelsQueries.ArticleAnswer::class])
object NoArticleAds : FeatureEntry {
    private val ads = setOf("advertisement_info", "advertisement_num", "ad_slot_data")

    private val adServer = Regex("https?://mp\\.weixin\\.qq\\.com/mp/getappmsgad([?#].*)?")

    /** The answer of the ad server when it has nothing to show. */
    private val nothing = JSONObject().put("base_resp", JSONObject().put("ret", 0)).put("advertisement_num", 0).put("advertisement_info", JSONArray())

    override fun FeatureScope.install() {
        val response = queries.method(WebQueries.PageRequest).returnType
            .getConstructor(String::class.java, String::class.java, InputStream::class.java)
        before(WebQueries.PageRequest) {
            val address = Members.call(args[1] ?: return@before, "getUrl").toString()
            if (adServer.matches(address)) returnEarly(response.newInstance("application/json", "utf-8", nothing.toString().byteInputStream()))
        }
        before(ChannelsQueries.ArticleAnswer) {
            val result = args[0] ?: return@before
            val answer = result.javaClass.instanceFields { !it.isPrimitive && it != String::class.java }.single().get(result) ?: return@before
            for (field in answer.javaClass.instanceFields { it == String::class.java }) {
                withoutAds(field.get(answer) as String? ?: continue)?.let { field.set(answer, it) }
            }
        }
    }

    /** The answer [text] with its ads taken out; null when it has none. */
    internal fun withoutAds(text: String): String? {
        if (ads.none { "\"$it\"" in text || "\\\"$it\\\"" in text }) return null
        return try {
            JSONObject(text).also(::empty).toString()
        } catch (_: JSONException) {
            null
        }
    }

    private fun empty(answer: JSONObject) {
        for (key in answer.keys().asSequence().toList()) {
            val value = answer.get(key)
            when {
                key in ads -> answer.put(key, nothingLike(value))
                value is JSONObject -> empty(value)
                // Some answers have another one as text.
                value is String && value.startsWith("{") -> withoutAds(value)?.let { answer.put(key, it) }
            }
        }
    }

    private fun nothingLike(value: Any): Any = when (value) {
        is JSONArray -> JSONArray()
        is JSONObject -> JSONObject()
        is Number -> 0
        else -> ""
    }
}
