package me.dartcv.nuke.capability.impl.steps

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.steps.StepLike
import me.dartcv.nuke.capability.spec.steps.StepRank
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiFailure
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult
import org.junit.Assert.assertEquals
import org.junit.Test

class StepHandlersTest {
    private val sent = mutableListOf<CgiRequest>()
    private var answer: CgiResult = CgiResult.Ok(0, 0, null, byteArrayOf())
    private val client = CgiClient { request, callback -> sent += request; callback(answer) }

    private fun friend(uid: String) = Peer(PeerType.FRIEND, uid)

    private fun entry(uid: String, steps: Long, place: Long, likes: Long, state: Long) =
        ProtoWriter().string(1, uid).varint(2, steps).varint(3, place).varint(4, likes).varint(5, state).toByteArray()

    private fun rank() = RecordingReply<StepRank.Response>().also { reply ->
        StepRankHandler(FakeHost(), FakeQueries(emptyMap(), "steps.rank")).also { it.client = client }.handle(FakeContext(), Unit, reply)
    }

    private fun like(peer: Peer = friend("a")) = RecordingReply<Unit>().also { reply ->
        StepLikeHandler(FakeHost(), FakeQueries(emptyMap(), "steps.like")).also { it.client = client }.handle(FakeContext(), StepLike.Request(peer, "r1"), reply)
    }

    @Test fun theRankingIsRead() {
        val body = ProtoWriter().bytes(2, entry("a", 9000, 1, 3, 0)).bytes(2, entry("b", 80, 2, 0, 1)).bytes(2, entry("me", 7, 3, 0, 2)).string(7, "r1").toByteArray()
        answer = CgiResult.Ok(0, 0, null, body)
        val expected = listOf(StepRank.Entry(friend("a"), 1, 9000, 3, true), StepRank.Entry(friend("b"), 2, 80, 0, false), StepRank.Entry(friend("me"), 3, 7, 0, false))
        assertEquals(StepRank.Response("r1", expected), rank().value)
        assertEquals("the latest", 1L, ProtoMessage.parse(sent.single().body).long(2))
    }

    @Test fun aLikeNamesFriendAndRanking() {
        assertEquals(listOf("ok"), like().log)
        val message = ProtoMessage.parse(sent.single().body)
        assertEquals(listOf("a", "r1"), listOf(2, 5).map { message.bytes(it)!!.decodeToString() })
        assertEquals(1L, message.long(4))
        assertEquals(listOf("INVALID_ARGUMENT false"), like(Peer(PeerType.GROUP, "g")).log)
        assertEquals("not sent", 1, sent.size)
    }

    @Test fun whatWentWrongIsSaid() {
        answer = CgiResult.Ok(4, -2, "too often", byteArrayOf())
        assertEquals(listOf("rejected -2 too often"), like().log)
        answer = CgiResult.Failed(CgiFailure.NO_ANSWER, "m")
        assertEquals(listOf("TIMEOUT false"), like().log)
        answer = CgiResult.Ok(0, 0, null, byteArrayOf(127))
        assertEquals(listOf("PROTOCOL_ERROR false"), rank().log)
    }
}
