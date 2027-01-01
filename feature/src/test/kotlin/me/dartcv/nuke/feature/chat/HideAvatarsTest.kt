package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class HideAvatarsTest {
    private class Frame(var state: Int = VISIBLE) : View(null) {
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    private val scope = FakeScope(FakeChat.queries).install(HideAvatars)

    private fun isHidden(talker: String, isSend: Int): Boolean {
        val frame = Frame()
        scope.show(TableMessage(field_talker = talker, field_isSend = isSend), Views(avatarMask = frame))
        return frame.state == View.GONE
    }

    @Test fun hidesWhoseTheOptionsSay() {
        fun hidden() = listOf(isHidden("wxid_a", 1), isHidden("wxid_a", 0), isHidden("1@chatroom", 1), isHidden("1@chatroom", 0))
        assertEquals(listOf(true, true, true, false), hidden())
        scope.change(HideAvatars.own, false)
        scope.change(HideAvatars.groups, true)
        assertEquals(listOf(false, true, false, true), hidden())
    }
}
