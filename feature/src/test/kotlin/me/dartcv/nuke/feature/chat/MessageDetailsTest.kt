package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.feature.message.MessageMenuStandIn
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class MessageDetailsTest {
    /** The time that WeChat has written, or not, before the module sees the row. */
    private class Time(private var state: Int) : TextView(null) {
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    private class Avatar(var state: Int = VISIBLE) : View(null) {
        override fun getVisibility() = state
    }

    private class Frame : RelativeLayout(null) {
        var state = VISIBLE
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    private class Row(val views: Views) : ViewGroup(null) {
        var upper = 0
        var cuts = true
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun getTag() = views
        override fun getPaddingTop() = upper
        override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) = Unit.also { upper = top }
        override fun getClipToPadding() = cuts
        override fun setClipToPadding(clip: Boolean) = Unit.also { cuts = clip }
    }

    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(FakeChat.queries + menu.results)
    private val message = messageWith(id = 7)
    private val frame = Frame()
    private val avatar = Avatar()
    private val row = Row(Views(avatarIV = avatar, avatarMask = frame))

    /** What the label over each avatar says. */
    private val labels = HashMap<View, String>()

    private fun install() {
        with(MessageDetails) { scope.installWith({ SPACE }) { frame, text -> if (text == null) labels -= frame else labels[frame] = text } }
    }

    private fun show(message: TableMessage = this.message, above: TableMessage? = null) = scope.show(message, row.views, row, above)

    private fun shownAfter(state: Int, message: TableMessage = this.message): Boolean =
        Time(state).also { scope.show(message, Views(timeTV = it)) }.visibility == View.VISIBLE

    @Test fun writesTheTimeOfEveryMessageOverItsAvatar() {
        install()
        show()
        assertEquals(dateText(1_700_000_000_000, "HH:mm:ss"), labels[frame])
        scope.change(MessageDetails.avatarFormat, "yyyy")
        show()
        assertEquals("2023", labels[frame])
        // Not valid.
        scope.change(MessageDetails.avatarFormat, "nope")
        show()
        assertEquals(8, labels[frame]?.length)
    }

    @Test fun leavesTheTimesOfWeChatAloneUnlessItIsAskedTo() {
        install()
        assertEquals(false, shownAfter(View.GONE))
        scope.change(MessageDetails.aboveMessage, true)
        assertTrue(shownAfter(View.GONE))
    }

    @Test fun theLabelGoesWithTheAvatar() {
        install()
        for (hide in listOf({ frame.state = View.INVISIBLE }, { frame.state = View.GONE }, { avatar.state = View.GONE })) {
            frame.state = View.VISIBLE
            avatar.state = View.VISIBLE
            show()
            assertEquals(1, labels.size)
            hide()
            show()
            assertEquals(0, labels.size)
        }
    }

    @Test fun aLineOfWeChatsOwnHasNoTime() {
        install()
        show()
        show(TableMessage(field_createTime = 0))
        assertEquals(0, labels.size)
    }

    @Test fun theLabelCanBeTurnedOff() {
        install()
        show()
        scope.change(MessageDetails.onAvatar, false)
        show()
        assertEquals(0 to 0, labels.size to row.upper)
    }

    @Test fun makesRoomForTheLabelUntilItEnds() {
        install()
        show()
        show()
        assertEquals(SPACE to false, row.upper to row.cuts)
        scope.close()
        assertEquals(0 to true, row.upper to row.cuts)
    }

    @Test fun mergedRowsStayCloseTogether() {
        // Installed first, and still after the other one when a row is filled.
        install()
        with(MergeRows) { scope.installWith { 6 } }
        val above = messageWith(id = 6)
        repeat(2) {
            frame.state = View.VISIBLE
            show()
            assertEquals(SPACE, row.upper)
            frame.state = View.VISIBLE
            show(above = above)
            assertEquals(-6 to 0, row.upper to labels.size)
        }
        scope.close()
        assertEquals(0, row.upper)
    }

    @Test fun hiddenAvatarsLeaveNoRoom() {
        install()
        scope.change(HideAvatars.groups, true)
        scope.install(HideAvatars)
        show()
        assertEquals(0 to 0, row.upper to labels.size)
    }

    @Test fun aLongTimeIsSmaller() {
        // Each sign takes a whole number of pixels, so the width does not shrink as evenly as the size.
        fun sizeFor(signs: Int, room: Int) = AvatarTimes.sizeFor(room, most = 22f, least = 14f) { size -> signs * ceil(size / 2) }
        assertEquals(22f, sizeFor(signs = 8, room = 104))
        assertEquals(18f, sizeFor(signs = 11, room = 104))
        assertEquals(14f, sizeFor(signs = 19, room = 104))
        // Not laid out yet.
        assertEquals(22f, sizeFor(signs = 8, room = 0))
    }

    @Test fun showsTheTimeAboveEveryMessageOrOnlyWhereWeChatDoes() {
        scope.change(MessageDetails.aboveMessage, true)
        install()
        assertTrue(shownAfter(View.GONE))
        // A line that has not been sent yet, or one of WeChat's own.
        assertEquals(false, shownAfter(View.GONE, TableMessage(field_createTime = 0)))
        scope.change(MessageDetails.everyMessage, false)
        assertEquals(false, shownAfter(View.GONE))
        assertTrue(shownAfter(View.VISIBLE))
    }

    @Test fun writesWhatTheOptionsSay() {
        val stored = StoredMessage(message)
        assertEquals("2023", MessageDetails.lineOf(stored, "yyyy", withIds = false))
        assertEquals("2023\n1 · 7 · 70", MessageDetails.lineOf(stored, "yyyy", withIds = true))
        // No format: the usual one.
        assertEquals(19, MessageDetails.lineOf(stored, "nope", withIds = false).length)
    }

    @Test fun showsWhatIsStoredFromTheMenu() {
        scope.showsDialogs = true
        install()
        menu.tap(scope, menu.open(scope, message).last())
        val values = scope.dialogs.single().sections.flatMap { it.rows }.map { it.value }
        assertTrue(values.toString(), values.containsAll(listOf("wxid_b", "1@chatroom", "7", "70", "hi")))
    }

    private fun messageWith(id: Long) =
        TableMessage(field_createTime = 1_700_000_000_000, field_talker = "1@chatroom", field_content = "wxid_b:\nhi", field_msgId = id, field_msgSvrId = 70)

    private companion object {
        const val SPACE = 5
    }
}
