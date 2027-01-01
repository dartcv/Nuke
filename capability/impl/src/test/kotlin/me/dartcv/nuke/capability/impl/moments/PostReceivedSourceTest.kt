package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PostReceivedSourceTest {
    @Suppress("PropertyName", "unused")
    class Post(@JvmField val field_userName: String, private val text: String, @JvmField val field_createTime: Int = NOW_S) {
        @JvmField val field_snsId = -1L
        @JvmField val field_sourceType = 2
        @JvmField val field_type = 1
        fun getTimeLine(): Any = Content(text)
    }

    class Content(@JvmField val ContentDesc: String)

    @Suppress("UNUSED_PARAMETER", "unused")
    object Host {
        private val storage = Storage()
        @JvmStatic fun store(known: Post?, answer: Any?, list: String, bit: Int): Long = 0
        @JvmStatic fun storage() = storage
    }

    class Storage {
        fun get(id: Long): Post? = stored.takeIf { id == -1L }
    }

    private val hooks = FakeHooks()
    private val store = methodOf(Host::class.java, "store")
    private val events = ArrayList<PostReceived.Payload>()

    @Before fun install() {
        val queries = FakeQueries(
            mapOf(
                MomentsQueries.StorePost to store,
                MomentsActionQueries.Storage to methodOf(Host::class.java, "storage"),
                MomentsQueries.Get to methodOf(Storage::class.java, "get"),
            ),
            "moments.received",
        )
        PostReceivedSource(hooks.service, queries, object : EventSink<PostReceived.Payload> {
            override fun emit(event: PostReceived.Payload) {
                events += event
            }
        }).apply { now = { NOW_S * 1000L } }.bootstrap()
    }

    private fun stored(post: Post, known: Post? = null, id: Long = -1): List<PostReceived.Payload> {
        events.clear()
        stored = post
        hooks.end(store, Outcome.Returned(id), known, null, "@__weixintimtline", 2)
        return events.toList()
    }

    @Test fun onlyNewPostsOfPeople() {
        val payload = PostReceived.Payload(Peer(PeerType.FRIEND, "wxid_a"), "18446744073709551615", NOW_S.toLong(), 1, Element.Text("a walk"))
        assertEquals(listOf(payload), stored(Post("wxid_a", "a walk")))
        assertEquals(listOf(payload.copy(content = null)), stored(Post("wxid_a", "")))
        assertEquals("it was there", emptyList<Any>(), stored(Post("wxid_a", "a walk"), known = Post("wxid_a", "a walk")))
        assertEquals("not stored", emptyList<Any>(), stored(Post("wxid_a", "a walk"), id = 0))
        assertEquals("old", emptyList<Any>(), stored(Post("wxid_a", "a walk", NOW_S - 90_000)))
        assertEquals("a shop", emptyList<Any>(), stored(Post("gh_shop", "a walk")))
    }

    private companion object {
        const val NOW_S = 1_700_000_000
        var stored: Post? = null
    }
}
