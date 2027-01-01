package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.protocol.SendLimiter
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.CheckFriend
import me.dartcv.nuke.capability.spec.contact.DeleteFriend
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.query.defs.ConversationQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FriendHandlersTest {
    interface AnyPart
    interface DeletingPart : AnyPart
    interface Answers
    class Service : Answers, DeletingPart {
        @Suppress("UNUSED_PARAMETER") fun delete(id: String, clears: Boolean, isComplaint: Boolean) = Unit.also { asked += listOf(id, clears, isComplaint) }
        @Suppress("UNUSED_PARAMETER") fun deleted(id: String, code: Int, clears: Boolean) = Unit
    }

    object Parts {
        @JvmStatic fun part(type: Class<*>): Any? = Service().takeIf { type == DeletingPart::class.java }
    }

    private val sent = ArrayList<CgiRequest>()
    private var answer: CgiResult = CgiResult.Ok(0, 0, null, byteArrayOf())
    private val deleted = Service::class.java.declaredMethods.single { it.name == "deleted" }
    private val hooks = FakeHooks()
    private val delete = DeleteFriendHandler(
        hooks.service, FakeHost(),
        FakeQueries(
            FakeDatabase.queries + mapOf(
                ConversationQueries.Part to Parts::class.java.getMethod("part", Class::class.java),
                ContactQueries.Delete to Service::class.java.declaredMethods.single { it.name == "delete" }, ContactQueries.Deleted to deleted,
            ),
            "contact.delete",
        ),
    )

    @Before fun reset() {
        asked.clear()
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf("wxid_a", "b@openim").map { listOf(it, null, "A", null) }
    }

    private fun friend(id: String) = Peer(PeerType.FRIEND, id)

    private fun check(peer: Peer = friend("wxid_a"), most: Int = 9) = RecordingReply<CheckFriend.Response>().also { reply ->
        val handler = CheckFriendHandler(FakeHost(), FakeQueries(FakeDatabase.queries, "contact.check"))
        handler.client = CgiClient { request, callback -> sent += request; callback(answer) }
        handler.limiter = SendLimiter(perCaller = most, global = most)
        handler.handle(FakeContext(), CheckFriend.Request(peer), reply)
    }

    private fun delete(peer: Peer, context: FakeContext = FakeContext()) =
        RecordingReply<Unit>().also { delete.handle(context, DeleteFriend.Request(peer), it) }

    @Test fun aNameConfirmsAFriendAndIsNotToldToAnybody() {
        answer = CgiResult.Ok(0, 0, null, ProtoWriter().varint(2, 0).string(4, "*a").toByteArray())
        assertEquals(CheckFriend.Response(true, null), check().value)
        assertEquals("wxid_a", ProtoMessage.parse(sent.single().body).bytes(2)!!.decodeToString())
    }

    @Test fun withoutANameTheServersWordsAreAllThereIs() {
        answer = CgiResult.Ok(0, 0, null, ProtoWriter().string(3, "not a friend").string(4, "").toByteArray())
        assertEquals(CheckFriend.Response(false, "not a friend"), check().value)
        answer = CgiResult.Ok(0, 0, null, byteArrayOf())
        assertEquals(CheckFriend.Response(false, null), check().value)
        answer = CgiResult.Ok(4, -34, "too often", byteArrayOf())
        assertEquals(listOf("rejected -34 too often"), check().log)
    }

    @Test fun asksOnlyAboutFriendsAndNotTooOften() {
        assertEquals(listOf("NOT_FOUND false"), check(friend("wxid_x")).log)
        assertEquals(listOf("INVALID_ARGUMENT false"), check(Peer(PeerType.GROUP, "1")).log)
        assertEquals(listOf("RATE_LIMITED true"), check(most = 0).log)
        assertEquals(0, sent.size)
    }

    @Test fun deletesAFriendWhenTheServerHas() {
        delete.bootstrap()
        val reply = delete(friend("wxid_a"))
        assertEquals(listOf(listOf<Any>("wxid_a", false, false)), asked)
        hooks.end(deleted, Outcome.Returned(null), "wxid_other", 0, false)
        assertEquals("another one, by the user", emptyList<String>(), reply.log)
        hooks.end(deleted, Outcome.Returned(null), "wxid_a", 0, false)
        hooks.end(deleted, Outcome.Returned(null), "wxid_a", 0, false)
        assertEquals(listOf("ok"), reply.log)
        val refused = delete(friend("wxid_a"))
        hooks.end(deleted, Outcome.Returned(null), "wxid_a", -1, false)
        assertEquals(listOf("rejected -1 WeChat did not delete the friend"), refused.log)
    }

    @Test fun deletesNobodyElse() {
        assertEquals(listOf("NOT_FOUND false"), delete(friend("wxid_x")).log)
        assertEquals(listOf("INVALID_ARGUMENT false"), delete(friend("b@openim")).log)
        assertEquals(listOf("CANCELLED false"), delete(friend("wxid_a"), FakeContext().apply { isCanceled = true }).log)
        assertEquals(0, asked.size)
    }

    private companion object {
        val asked = ArrayList<List<Any>>()
    }
}
