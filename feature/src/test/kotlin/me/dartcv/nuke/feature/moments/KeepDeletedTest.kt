package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class KeepDeletedTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Storage {
        val posts = HashMap<Long, HostPost>()
        val updated = ArrayList<Long>()

        fun storeAnswer(user: String, list: Int, posts: java.util.LinkedList<*>, start: String) = Unit
        fun storePost(known: HostPost?, state: HostState, user: String, list: Int): Long = 0
        fun removeComment(post: Long, comment: Any) = Unit
        fun unlist(where: String) = Unit
        fun unlistAlbum(user: String, own: Boolean, where: String) = Unit
        fun unlistNewer(start: String) = Unit
        fun unlistNewerAlbum(user: String, own: Boolean, start: String) = Unit
        fun delete(id: Long): Boolean = true
        fun get(id: Long): HostPost? = posts[id]
        fun update(id: Long, post: HostPost): Boolean = updated.add(id)

        companion object {
            @JvmStatic fun ownId() = "wxid_me"
        }
    }

    private fun method(name: String) = Storage::class.java.declaredMethods.single { it.name == name }
    private val unlist = HostPost::class.java.getMethod("removeSourceFlag", Int::class.java)
    private val timeText = HostRow::class.java.getMethod("timeText")
    private val scope = FakeScope(
        mapOf(
            MomentsQueries.StoreAnswer to method("storeAnswer"), MomentsQueries.StorePost to method("storePost"),
            MomentsQueries.RemoveComment to method("removeComment"), MomentsQueries.Unlist to unlist,
            MomentsQueries.UnlistFromTimeline to method("unlist"), MomentsQueries.UnlistFromAlbum to method("unlistAlbum"),
            MomentsQueries.UnlistNewer to method("unlistNewer"), MomentsQueries.UnlistNewerFromAlbum to method("unlistNewerAlbum"),
            MomentsQueries.Delete to method("delete"), MomentsQueries.Get to method("get"), MomentsQueries.Update to method("update"),
            MomentsQueries.OwnId to method("ownId"), MomentsQueries.OfRow to HostRow::class.java.getMethod("toStored"), MomentsQueries.TimeText to timeText,
        ),
    ).install(KeepDeleted)
    private val storage = Storage()
    private val deleted = "#${R.string.moments_deleted}"

    private fun unlistWhileStoring(post: HostPost) = scope.call(method("storeAnswer"), "timeline", 2, java.util.LinkedList<Any>(), "") {
        scope.call(unlist, 2, receiver = post) { post.removeSourceFlag(2) }
    }

    private fun timeOf(post: HostPost) = HostRow(post).let { row -> scope.call(timeText, receiver = row) { row.timeText() } }

    private fun store(known: HostPost, answer: HostState): String {
        scope.call(method("storePost"), known, answer, "timeline", 2) { 0L }
        return answer.toString()
    }

    @Test fun aPostThatAnAnswerLacksStaysAndSaysSo() {
        val post = HostPost()
        unlistWhileStoring(post)
        assertEquals(2, post.field_sourceType and 2)
        assertEquals("1 hour ago · $deleted", timeOf(post))
    }

    @Test fun othersLeave() {
        val own = HostPost(field_userName = "wxid_me")
        unlistWhileStoring(own)
        val unwanted = HostPost()
        scope.call(unlist, 2, receiver = unwanted) { unwanted.removeSourceFlag(2) }
        assertEquals(listOf(0, 0), listOf(own.field_sourceType, unwanted.field_sourceType))
        assertEquals("1 hour ago", timeOf(unwanted))
    }

    @Test fun keptPostsStayInTheLists() {
        var where = ""
        scope.call(method("unlist"), " where a") { where = it[0] as String }
        assertEquals(" where a AND (sourceType & 16777216) = 0", where)
        scope.call(method("unlistAlbum"), "wxid_a", false, " WHERE b") { where = it[2] as String }
        assertEquals(" WHERE b AND (sourceType & 16777216) = 0", where)
        scope.call(method("unlistNewer"), "5") { error("runs") }
        scope.call(method("unlistNewerAlbum"), "wxid_a", false, "5") { error("runs") }
    }

    @Test fun aPostThatComesBackIsNoLongerMarked() {
        val post = HostPost()
        unlistWhileStoring(post)
        store(post, HostState())
        // WeChat puts it into the list again and stores that.
        assertEquals(0, post.field_sourceType)
    }

    @Test fun onlyOwnPostsAreDeleted() {
        storage.posts[1] = HostPost()
        storage.posts[2] = HostPost(field_userName = "wxid_me")
        assertEquals(false, scope.call(method("delete"), 1L, receiver = storage) { error("runs") })
        assertEquals(listOf(1L), storage.updated)
        assertNotEquals("1 hour ago", timeOf(storage.posts.getValue(1)))
        assertEquals(true, scope.call(method("delete"), 2L, receiver = storage) { true })
        assertEquals(true, scope.call(method("delete"), 3L, receiver = storage) { true })
    }

    @Test fun lostCommentsComeBackMarked() {
        val post = HostPost(field_attrBuf = "1 wxid_b hi\n2 wxid_c yes\n3 wxid_me mine".toByteArray())
        assertEquals("2 wxid_c yes\n1 wxid_b [$deleted] hi", store(post, HostState.of("2 wxid_c yes")))
        // Marked once only.
        post.field_attrBuf = "1 wxid_b [$deleted] hi".toByteArray()
        val answer = HostState()
        assertEquals("1 wxid_b [$deleted] hi", store(post, answer))
        assertEquals(listOf(1, 1), listOf(answer.CommentCount, answer.CommentUserListCount))
    }

    @Test fun anAnswerThatTellsLessChangesNothing() {
        val post = HostPost(field_attrBuf = "1 wxid_b hi".toByteArray())
        assertEquals("", store(post, HostState().apply { NoChange = 1 }))
        assertEquals("", store(post, HostState().apply { CommentCount = 1 }))
        assertEquals("", store(HostPost(), HostState()))
    }

    @Test fun commentsAreNotRemoved() {
        scope.call(method("removeComment"), 1L, "comment") { error("runs") }
    }
}
