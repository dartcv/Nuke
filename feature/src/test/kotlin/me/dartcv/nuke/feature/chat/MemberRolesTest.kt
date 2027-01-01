package me.dartcv.nuke.feature.chat

import android.widget.TextView
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroupMembers.Member
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.chat.MemberRoles.Role
import me.dartcv.nuke.feature.message.TableMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class MemberRolesTest {
    private val scope = FakeScope(FakeChat.queries)
    private val marked = ArrayList<Role>()
    private var now = 0L

    init {
        with(MemberRoles) { scope.installWith({ now }) { _, role -> marked += role } }
        scope.runPosted()
    }

    /** The marks of the message that [sender] wrote. */
    private fun marksOf(sender: String, group: String = "1@chatroom"): List<Role> {
        marked.clear()
        scope.show(TableMessage(field_talker = group, field_content = "$sender:\nhi"), Views(userTV = TextView(null)))
        return marked.toList()
    }

    private fun answer(owner: String?, vararg admins: String) {
        val members = admins.map { Member(it, null, isAdmin = true) } + Member("wxid_x", null, isAdmin = false)
        scope.calls.removeAt(0).callback(CapResult.Ok(ListGroupMembers.Response(owner, members)))
        scope.runPosted()
    }

    @Test fun marksTheOwnerAndTheAdministrators() {
        assertEquals(emptyList<Role>(), marksOf("wxid_a"))
        answer("wxid_a", "wxid_a", "wxid_b")
        assertEquals(listOf(Role.OWNER), marksOf("wxid_a"))
        assertEquals(listOf(Role.ADMIN), marksOf("wxid_b"))
        assertEquals(emptyList<Role>(), marksOf("wxid_x"))
        assertEquals("asked once", 0, scope.calls.size)
    }

    @Test fun asksAgainAfterAWhileAndKeepsWhatItKnewUntilThen() {
        marksOf("wxid_a")
        answer("wxid_a")
        now = 61_000
        assertEquals(listOf(Role.OWNER), marksOf("wxid_a"))
        answer(null, "wxid_a")
        assertEquals(listOf(Role.ADMIN), marksOf("wxid_a"))
    }

    @Test fun asksOnlyInGroups() {
        marksOf("wxid_a", group = "wxid_a")
        assertEquals(0, scope.calls.size)
    }
}
