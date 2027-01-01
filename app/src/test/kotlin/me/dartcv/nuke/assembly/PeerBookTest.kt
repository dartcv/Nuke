package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapabilityInfo
import me.dartcv.nuke.capability.client.DynamicCapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class PeerBookTest {
    private val answers = ArrayDeque<CapResult<JSONObject>>()
    private val asked = ArrayList<String>()
    private val loads = CopyOnWriteArrayList<String>()
    private val book = PeerBook(object : DynamicCapabilityClient {
        override fun describe(caller: Caller): List<CapabilityInfo> = emptyList()
        override fun callJson(id: String, input: JSONObject, caller: Caller, options: CallOptions) = object : Call<JSONObject> {
            override fun execute(): CapResult<JSONObject> {
                asked += "$id ${input.getInt("offset")} ${caller == Caller.WebUi}"
                return answers.removeFirst()
            }
            override fun enqueue(callback: (CapResult<JSONObject>) -> Unit) = Unit
            override fun cancel() = Unit
        }
    }) { url -> loads += url; "data:$url".takeIf { url != "https://gone" } }

    private fun entry(id: String, picture: Any? = null) = JSONObject().put("name", "n$id").put("avatarUrl", picture ?: JSONObject.NULL)
    private fun peer(id: String, picture: String? = null) = entry(id, picture).put("peer", JSONObject().put("id", id))
    private fun page(field: String, total: Int, vararg entries: JSONObject) = CapResult.Ok(JSONObject().put("total", total).put(field, JSONArray(entries.toList())))

    @Test fun readsEveryPageOfAllKinds() {
        answers += listOf(
            page("friends", 3, peer("a"), peer("b")), page("friends", 3, peer("c")), page("groups", 1, peer("g")), page("accounts", 1, entry("o").put("id", "o")),
        )
        val kinds = listOf("a" to "friend", "b" to "friend", "c" to "friend", "g" to "group", "o" to "official")
        assertEquals(kinds.map { (id, kind) -> mapOf("id" to id, "name" to "n$id", "kind" to kind) }, book.read())
        assertEquals(listOf("contact.list_friends 0 true", "contact.list_friends 2 true", "group.list 0 true", "contact.list_official 0 true"), asked)
    }

    @Test fun picturesOfThoseInTheList() {
        assertEquals("before there is a list", emptyMap<String, String>(), book.pictures(listOf("a")))
        answers += listOf(
            page("friends", 3, peer("a", "https://a"), peer("b", "https://gone"), peer("c")), page("groups", 1, peer("g", "https://g")),
            page("accounts", 1, entry("o", "https://o").put("id", "o")),
        )
        book.read()
        val all = mapOf("a" to "data:https://a", "g" to "data:https://g", "o" to "data:https://o")
        assertEquals(all, book.pictures(listOf("a", "a", "b", "c", "g", "o", "https://elsewhere")))
        assertEquals(all, book.pictures(listOf("a", "b", "g", "o")))
        assertEquals("only the missing one again", mapOf("https://a" to 1, "https://g" to 1, "https://gone" to 2, "https://o" to 1), loads.groupingBy { it }.eachCount().toSortedMap())
    }

    @Test fun tooManyPicturesAtOnce() {
        assertThrows(IllegalArgumentException::class.java) { book.pictures(List(17) { "$it" }) }
    }

    @Test fun anEmptyPageEndsTheList() {
        answers += listOf(page("friends", 5), page("groups", 0), page("accounts", 0))
        assertEquals(emptyList<Any>(), book.read())
    }

    @Test fun aRefusalReachesThePage() {
        answers += CapResult.Err(CapError(ErrorCode.NOT_READY, "later"))
        assertEquals("NOT_READY", assertThrows(BridgeError::class.java) { book.read() }.code)
    }
}
