package me.dartcv.nuke.capability

import me.dartcv.nuke.capability.codec.Codec
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.codec.StrictJson
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.generated.capability.api.GeneratedCodecs
import me.dartcv.nuke.generated.capability.api.GeneratedContracts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeneratedCodecsTest {
    private fun <T> read(codec: Codec<T>, json: String): T = codec.decode(StrictJson.parseObject(json), "$")

    private fun problem(codec: Codec<*>, json: String) = assertThrows(DecodeException::class.java) { read(codec, json) }.message

    @Test fun modelsSurviveARoundTrip() {
        val codec = GeneratedCodecs.GetAccount_Response
        for (value in listOf(GetAccount.Response("9007199254740993", "a \"\n"), GetAccount.Response("1", null))) {
            assertEquals(value, read(codec, codec.encode(value).toString()))
        }
    }

    @Test fun contentsSurviveARoundTrip() {
        val codec = GeneratedCodecs.SendMessage_Request
        val contents = listOf(
            Element.Text("a"), Element.Picture("a.jpg", original = true), Element.Video("a.mp4"), Element.Voice("a.mp3"), Element.Sticker("a.gif"),
            Element.Document("a.pdf", "b.pdf"), Element.Link("a", "https://a.example/b", "c", "d.jpg"),
        )
        for (content in contents) {
            val request = SendMessage.Request(Peer(PeerType.FRIEND, "wxid_a"), content)
            assertEquals(request, read(codec, codec.encode(request).toString()))
        }
        assertEquals("a link leads to the web", "$.content.url", problem(codec, codec.encode(SendMessage.Request(Peer(PeerType.FRIEND, "wxid_a"), Element.Link("a", "weixin://b"))).toString())?.substringBefore(':'))
    }

    @Test fun problemsNameTheField() {
        val codec = GeneratedCodecs.GetAccount_Response
        assertEquals("$.uid: is required", problem(codec, "{\"nickname\":null}"))
        assertEquals("$.uid: expected a string", problem(codec, "{\"uid\":1}"))
        assertEquals("$: unknown field \"x\"", problem(codec, "{\"uid\":\"1\",\"x\":1}"))
    }

    @Test fun schemasAreObjects() {
        for (c in GeneratedContracts.capabilities) {
            for (schema in listOf(c.inputSchema, c.outputSchema)) assertEquals("object", StrictJson.parseObject(schema).getString("type"))
        }
    }
}
