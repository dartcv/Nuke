package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.DynamicCapabilityClient
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The user's friends, groups and official accounts, for the settings page to choose from. Blocks. */
internal class PeerBook(
    private val client: DynamicCapabilityClient,
    private val load: (url: String) -> String? = { RemotePicture.load(it, SIDE) },
) {
    /** By id, for those in the last list. They stay here, so that the page cannot have the module ask just any server. */
    @Volatile
    private var addresses = emptyMap<String, String>()

    /** Pictures by address; those that were not asked for the longest time go first. */
    private val loaded = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > KEPT
    }

    private val workers = ThreadPoolExecutor(WORKERS, WORKERS, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "nuke-pictures").apply { isDaemon = true } }
        .apply { allowCoreThreadTimeOut(true) }

    fun read(): List<Map<String, Any?>> {
        val found = HashMap<String, String>()
        val all = all("contact.list_friends", "friends", "friend", found) + all("group.list", "groups", "group", found) +
            all("contact.list_official", "accounts", "official", found)
        addresses = found
        return all
    }

    /** The pictures of those in [ids] that have one and could be loaded, by id. */
    fun pictures(ids: List<String>): Map<String, String> {
        require(ids.size <= MAX_PICTURES) { "More than $MAX_PICTURES pictures at once" }
        val known = addresses
        val asked = ids.distinct().mapNotNull { id -> known[id]?.let { url -> id to workers.submit<String?> { picture(url) } } }
        return buildMap { for ((id, picture) in asked) picture.get()?.let { put(id, it) } }
    }

    private fun picture(url: String): String? =
        synchronized(loaded) { loaded[url] } ?: load(url)?.also { synchronized(loaded) { loaded[url] = it } }

    private fun all(capability: String, field: String, kind: String, urls: MutableMap<String, String>): List<Map<String, Any?>> {
        val found = LinkedHashMap<String, Map<String, Any?>>()
        var offset = 0
        while (true) {
            val answer = when (val result = client.callJson(capability, JSONObject().put("offset", offset).put("limit", PAGE), Caller.WebUi).execute()) {
                is CapResult.Ok -> result.value
                is CapResult.Err -> throw BridgeError(result.error.code.name, result.error.message)
            }
            val page = answer.getJSONArray(field)
            for (index in 0 until page.length()) {
                val entry = page.getJSONObject(index)
                val id = (entry.optJSONObject("peer") ?: entry).getString("id")
                found[id] = mapOf("id" to id, "name" to entry.getString("name"), "kind" to kind)
                (entry.opt("avatarUrl") as? String)?.let { urls[id] = it }
            }
            offset += page.length()
            if (page.length() == 0 || offset >= answer.getInt("total")) return found.values.toList()
        }
    }

    private companion object {
        const val PAGE = 500

        /** The page draws them with 34 dp; no screen has more than 4 px to one of them. */
        const val SIDE = 136
        const val MAX_PICTURES = 16
        const val WORKERS = 4

        /** About 8 KB each. */
        const val KEPT = 300
    }
}
