package me.dartcv.nuke.host.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("unused")
class StoredPostTest {
    private open class Row {
        @JvmField var field_snsId = 7L
        @JvmField var field_userName: String? = "wxid_a"
        @JvmField var field_createTime = 100
        @JvmField var field_sourceType = 2
        @JvmField var field_likeFlag = 1
    }

    private class Content(@JvmField var ContentDesc: String?)

    private class SnsInfo(private val text: String?) : Row() {
        fun getTimeLine() = Content(text)
    }

    @Test fun readsTheColumns() {
        val post = StoredPost(SnsInfo("hello"))
        assertEquals(listOf(7L, "wxid_a", 100L, "hello"), listOf(post.id, post.author, post.createTime, post.text))
        assertTrue(post.isLiked)
        assertFalse(post.isAd)
        assertEquals("", StoredPost(SnsInfo(null)).text)
    }

    @Test fun changesTheLists() {
        val row = SnsInfo("")
        StoredPost(row).lists = 2 or 32
        assertEquals(34, row.field_sourceType)
        assertTrue(StoredPost(row).isAd)
    }

    @Test fun aMissingColumnIsNoZero() {
        assertThrows(IllegalStateException::class.java) { StoredPost(SnsInfo("")).kind }
    }
}
