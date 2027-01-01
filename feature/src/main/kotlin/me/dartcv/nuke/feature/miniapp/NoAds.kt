package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Mini programs get no ads: WeChat leaves out the one before the start, and tells those that ask for one for their pages that there is
 * none at the moment, which every mini program has to expect. The main process is there too, as it prepares the start.
 */
@Feature(id = "miniapp.no_ads", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.SplashAds::class, MiniAppQueries.Invoke::class, MiniAppQueries.Answer::class])
object NoAds : FeatureEntry {
    enum class Kind { SPLASH, PAGE, VIDEO }

    val kinds = enumSetOption(Kind.SPLASH, Kind.PAGE, Kind.VIDEO)

    /** The answer of the ad server when it has nothing to show. */
    internal val NO_ADS: String = JSONObject().put("ret", 0).put("advertisement_num", 0).put("advertisement_info", JSONArray())
        .let { JSONObject().put("err_no", 0).put("data", it.toString()) }
        .let { JSONObject().put("errMsg", "operateWXData:ok").put("data", it.toString()) }
        .toString()

    /** Places of ads, as numbered by the ad server: before and in videos, and those that give a reward, which the user asks for. */
    private val videos = setOf("5010365819466098", "7090665964306299")
    private val rewarded = setOf("1030436212907001", "4101952574125419")

    override fun FeatureScope.install() {
        val answer = queries.method(MiniAppQueries.Answer)
        mapResult<Boolean>(MiniAppQueries.SplashAds) { it && Kind.SPLASH !in config[kinds] }
        before(MiniAppQueries.Invoke) {
            if (args[0] != "operateWXData") return@before
            val kind = kindOf(args[1] as? String ?: return@before) ?: return@before
            if (kind !in config[kinds]) return@before
            Members.invoke(answer, receiver, args[3], NO_ADS, args[5])
            returnEarly("")
        }
    }

    /** The kind of ad that the call with these [arguments] asks for; null when it asks for something else or for a reward. */
    internal fun kindOf(arguments: String): Kind? {
        if ("webapi_getadvert" !in arguments) return null
        val place = try {
            val request = JSONObject(JSONObject(arguments).optString("data"))
            if (request.optString("api_name") != "webapi_getadvert") return null
            JSONObject(request.optString("data")).optString("pos_id")
        } catch (_: JSONException) {
            return null
        }
        return when (place) {
            in rewarded -> null
            in videos -> Kind.VIDEO
            else -> Kind.PAGE
        }
    }
}
