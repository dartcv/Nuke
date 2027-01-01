package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NoAdsTest {
    @Suppress("unused")
    private class Post(val isAd: Boolean)

    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun page(request: Any): List<Post> = error("runs")
        fun storeWithPosts(ads: List<Any>) = Unit
        fun store(ads: List<Any>) = Unit
    }

    private val page = Host::class.java.getDeclaredMethod("page", Any::class.java)
    private val stores = listOf("storeWithPosts", "store").map { Host::class.java.getDeclaredMethod(it, List::class.java) }
    private val scope = FakeScope(mapOf(MomentsQueries.TimelinePage to page, MomentsQueries.StoreAds to stores)).install(NoAds)
    private val post = Post(false)

    @Test fun storesNone() = stores.forEach { store -> scope.call(store, emptyList<Any>(), receiver = Host()) { error("runs") } }

    @Test fun showsNoneThatAreStored() =
        assertEquals(listOf(post), scope.call(page, "request", receiver = Host()) { listOf(Post(true), post, Post(true)) })

    @Test fun leavesOtherPagesAlone() {
        val posts = listOf(post)
        assertSame(posts, scope.call(page, "request", receiver = Host()) { posts })
    }
}
