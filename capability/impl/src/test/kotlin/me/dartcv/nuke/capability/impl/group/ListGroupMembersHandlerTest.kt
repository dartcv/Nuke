package me.dartcv.nuke.capability.impl.group

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroupMembers.Member
import me.dartcv.nuke.protocol.codec.ProtoField
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoValue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ListGroupMembersHandlerTest {
    @Before fun reset() = FakeDatabase.reset()

    private fun members() = RecordingReply<ListGroupMembers.Response>().also {
        ListGroupMembersHandler(FakeQueries(FakeDatabase.queries, "group.members")).handle(FakeContext(), ListGroupMembers.Request("1@chatroom"), it)
    }

    private fun text(number: Int, value: String) = ProtoField(number, ProtoValue.Bytes(value.encodeToByteArray()))
    private fun number(number: Int, value: Long) = ProtoField(number, ProtoValue.Varint(value))
    private fun member(vararg fields: ProtoField) = ProtoField(1, ProtoValue.Bytes(ProtoMessage(fields.toList()).encode()))

    @Test fun readsTheRolesFromTheRow() {
        val data = ProtoMessage(listOf(member(text(1, "wxid_a"), text(2, "Boss")), member(text(1, "wxid_b"), number(3, 2049), text(4, "wxid_a")), member(text(1, "wxid_c"), number(3, 1)), number(2, 0)))
        FakeDatabase.tables["chatroom"] = listOf(listOf("wxid_a", data.encode()))
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_b", "Bob"), listOf("wxid_c", ""))
        val expected = listOf(Member("wxid_a", "Boss", isAdmin = false), Member("wxid_b", null, isAdmin = true, name = "Bob", inviter = "wxid_a"), Member("wxid_c", null, isAdmin = false))
        assertEquals(ListGroupMembers.Response("wxid_a", expected), members().value)
        assertEquals(listOf(listOf("1@chatroom"), listOf("wxid_a", "wxid_b", "wxid_c")), FakeDatabase.asked.map { it.second })
    }

    @Test fun saysWhatIsMissing() {
        FakeDatabase.tables["chatroom"] = listOf(listOf("", null))
        assertEquals(ListGroupMembers.Response(null, emptyList()), members().value)
        FakeDatabase.tables["chatroom"] = emptyList()
        assertEquals("NOT_FOUND false", members().log.single())
        FakeDatabase.isOpen = false
        assertEquals("NOT_READY true", members().log.single())
    }
}
