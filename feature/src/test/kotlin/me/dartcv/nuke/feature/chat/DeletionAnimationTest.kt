package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeletionAnimationTest {
    object Storage {
        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun delete(id: Long, talker: String) = 1
    }

    private class Row(private val views: Views) : ViewGroup(null) {
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun getTag() = views
        override fun isShown() = true
    }

    private val delete = Storage::class.java.getDeclaredMethod("delete", Long::class.javaPrimitiveType, String::class.java)
    private val gone = mutableListOf<View>()
    private var onMain = true
    private val scope = FakeScope(FakeChat.queries + (MessageQueries.Delete to delete))
        .also { with(DeletionAnimation) { it.installWith({ onMain }) { row -> gone += row } } }

    private fun row(id: Long) = Views().let { views -> Row(views).also { scope.show(TableMessage(field_msgId = id), views, it) } }

    @Test fun theRowOfTheDeletedMessageGoes() {
        row(1)
        val second = row(2)
        scope.call(delete, 2L, "wxid_a") { 1 }
        scope.call(delete, 1L, "wxid_other") { 1 }
        onMain = false
        scope.call(delete, 1L, "wxid_a") { 1 }
        assertEquals(listOf<View>(second), gone)
    }

    @Test fun theDustStartsAtTheLeftAndIsGoneAtTheEnd() {
        assertEquals(0f, DeletionAnimation.stage(0f, 0f))
        assertTrue(DeletionAnimation.stage(0.3f, 0.1f) > DeletionAnimation.stage(0.3f, 0.5f))
        assertEquals(1f, DeletionAnimation.stage(1f, 1f))
    }
}
