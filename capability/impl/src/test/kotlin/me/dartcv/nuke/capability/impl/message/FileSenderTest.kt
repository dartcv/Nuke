package me.dartcv.nuke.capability.impl.message

import android.content.Context
import android.content.ContextWrapper
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MessageSendQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.xml.parsers.DocumentBuilderFactory

@Suppress("UNUSED_PARAMETER", "unused") // Called by reflection, with what WeChat's methods take.
class FileSenderTest {
    interface Service
    interface Shares : Service

    /** In the place of WeChat's services for what is shared, for stickers and for the files of voices. */
    class Sharing : Shares, java.io.Serializable {
        fun picture(context: Context, to: String, path: String, type: Int, a: String, b: String, quoted: Any?) { calls += "picture $to ${File(path).name} $type" }
        fun video(context: Context, to: String, path: String, picture: String, a: Int, b: Int, c: Boolean, d: Boolean, e: String, f: String) {
            calls += "video $to ${File(path).name}"
        }
        fun addSticker(context: Context, path: String): String? = STICKER.takeIf { takesStickers }.also { calls += "add ${File(path).name}"; known += STICKER }
        fun sticker(context: Context, to: String, name: String): Boolean = (name in known).also { calls += "sticker $to $name" }

        /** WeChat spreads the voices over folders, and makes one only for somebody who is going to write there. */
        fun voicePath(key: Key, name: String, isForWriting: Boolean, isNew: Boolean) =
            File(File(voices, "0f/3a").apply { if (isForWriting) mkdirs() }, "msg_$name.amr").path
    }

    class Key {
        companion object {
            @JvmField val EMPTY = Key()
        }
    }

    /** WeChat's makes a timer for itself, and threw this on the module's own threads. */
    class Upload(val name: String, type: Int) {
        init {
            check(isOnMain) { "looper and serial is null!" }
            calls += "upload $name"
        }
    }

    class Queue {
        fun add(upload: Any): Boolean = true
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Any?) = Unit
    }

    class Table {
        fun insert(message: FakeMessage, tell: Boolean) = 0L
        fun update(id: Long, message: FakeMessage, tell: Boolean) = 0
    }

    /** With the field that holds the id, as WeChat's request for a text. */
    class Request(to: String, text: String, type: Int, flags: Int, extra: Any?, source: String?) {
        @JvmField val id = 1L
    }

    class Result(@JvmField val first: Int, @JvmField val second: Long?)

    object Host {
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @JvmStatic fun service(type: Class<*>): Service = Sharing().also { assertEquals(Shares::class.java, type) }
        @JvmStatic fun application(): Context = object : ContextWrapper(null) {
            override fun getExternalFilesDir(type: String?) = storage
        }
        @JvmStatic fun newVoice(to: String, prefix: String): String? = "${prefix}1".also { calls += "voice $to" }
        @JvmStatic fun finish(name: String, length: Int, flag: Int, quoted: Any?, source: String?): Boolean = true.also { calls += "finish $name $length" }
        @JvmStatic fun create(path: String): OutputStream = File(path).outputStream()
        @JvmStatic fun parse(xml: String): StringBuilder? = StringBuilder(xml)
        @JvmStatic fun send(app: StringBuilder, id: String, name: String, to: String, path: String?, picture: ByteArray?): Result {
            calls += "app [$id$name] $to ${File(path!!).name}"
            xml = app.toString()
            return result
        }
    }

    @get:Rule val temporary = TemporaryFolder()
    private val hooks = FakeHooks()
    private val insert = methodOf(Table::class.java, "insert")
    private val update = methodOf(Table::class.java, "update")
    private val queries = FakeQueries(
        FakeDatabase.queries + mapOf(
            MessageQueries.NewText to Request::class.java.declaredConstructors.single(), MessageQueries.NewTextId to Request::class.java.getField("id"),
            MessageQueries.Queue to methodOf(Host::class.java, "queue"), MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
            MessageQueries.Update to update, MessageQueries.RequestEnd to methodOf(Queue::class.java, "onSceneEnd"),
            MessageQueries.ParseApp to methodOf(Host::class.java, "parse"), MessageQueries.SendApp to methodOf(Host::class.java, "send"),
            MessageQueries.Insert to insert, MessageQueries.Application to methodOf(Host::class.java, "application"),
            MessageQueries.NewVoiceUpload to Upload::class.java.declaredConstructors.single(),
            MessageSendQueries.Service to methodOf(Host::class.java, "service"), MessageSendQueries.SendPicture to methodOf(Sharing::class.java, "picture"),
            MessageSendQueries.SendVideo to methodOf(Sharing::class.java, "video"), MessageSendQueries.AddSticker to methodOf(Sharing::class.java, "addSticker"),
            MessageSendQueries.SendSticker to methodOf(Sharing::class.java, "sticker"), MessageSendQueries.NewVoice to methodOf(Host::class.java, "newVoice"),
            MessageSendQueries.VoicePath to methodOf(Sharing::class.java, "voicePath"), MessageSendQueries.Create to methodOf(Host::class.java, "create"),
            MessageSendQueries.FinishVoice to methodOf(Host::class.java, "finish"),
            // Android decodes nothing in a test, so the encoder is never asked.
            MessageSendQueries.OpenEncoder to insert, MessageSendQueries.Encode to insert, MessageSendQueries.CloseEncoder to insert,
        ),
        "message.send",
    )
    private val handler = SendMessageHandler(hooks.service, FakeHost(), queries).apply {
        bootstrap()
        files.sizeOf = { if (it.extension == "txt") 0 else 100 }
        files.onMain = { work -> isOnMain = true; work(); isOnMain = false }
        files.makeVoice = { file, _ -> Silk.read(file.readBytes()) ?: throw IOException("The file has no sound") }
    }
    private val feature = Caller.Feature("media.test")

    @Before fun reset() {
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_a", null, "A", null))
        storage = temporary.newFolder("storage")
        voices = temporary.newFolder("voices")
        calls.clear()
        known.clear()
        takesStickers = true
        result = Result(0, 9)
    }

    private fun file(name: String, content: String = "x"): String = File(temporary.root, name).apply { writeText(content) }.path

    private fun send(content: Element, caller: Caller = feature, context: FakeContext = FakeContext(caller)) =
        RecordingReply<SendMessage.Response>().also { handler.handle(context, SendMessage.Request(Peer(PeerType.FRIEND, "wxid_a"), content), it) }

    private fun stored(type: Int, talker: String = "wxid_a", isSend: Int = 1, id: Long = 5) =
        hooks.end(insert, Outcome.Returned(id), FakeMessage(talker, type = type, isSend = isSend), true)

    @Test fun aPictureIsSentOnceItsMessageIsStored() {
        val reply = send(Element.Picture(file("a.jpg"), original = true))
        assertEquals(listOf("picture wxid_a a.jpg 1"), calls)
        stored(type = 3, talker = "wxid_b")
        stored(type = 3, isSend = 0)
        stored(type = 1)
        stored(type = 3, id = -1)
        assertEquals("other messages", emptyList<String>(), reply.log)
        stored(type = 3)
        stored(type = 3)
        assertEquals(listOf("ok"), reply.log)
        assertEquals(listOf("INVALID_ARGUMENT false"), send(Element.Picture(file("a.txt"))).log)
    }

    @Test fun aVideo() {
        val reply = send(Element.Video(file("a.mp4")))
        stored(type = 43)
        assertEquals(listOf("video wxid_a a.mp4") to listOf("ok"), calls to reply.log)
    }

    @Test fun aStickerIsAddedOnlyWhenWeChatDoesNotKnowIt() {
        send(Element.Sticker(file("a.gif")))
        assertEquals(listOf("sticker wxid_a $STICKER", "add a.gif", "sticker wxid_a $STICKER"), calls)
        calls.clear()
        send(Element.Sticker(file("a.gif")))
        assertEquals(listOf("sticker wxid_a $STICKER"), calls)
        known.clear()
        takesStickers = false
        assertEquals(listOf("rejected 0 WeChat did not take the sticker"), send(Element.Sticker(file("a.gif"))).log)
    }

    @Test fun aVoiceIsPutWhereWeChatKeepsThem() {
        val silk = "\u0002#!SILK_V3\u0001\u0000a\u0001\u0000b"
        assertEquals(listOf("ok"), send(Element.Voice(file("a.silk", silk))).log)
        assertEquals(listOf("voice wxid_a", "finish amr_1 40", "upload amr_1"), calls)
        assertArrayEquals(silk.toByteArray(), File(voices, "0f/3a/msg_amr_1.amr").readBytes())
        assertEquals(listOf("INVALID_ARGUMENT false"), send(Element.Voice(file("a.txt"))).log)
    }

    @Test fun aVoiceThatWeChatFailsOnIsAnswered() {
        handler.files.onMain = { it() }
        assertEquals("and WeChat goes on", listOf("fail InvocationTargetException"), send(Element.Voice(file("a.silk", "\u0002#!SILK_V3\u0001\u0000a"))).log)
    }

    @Test fun aDocumentIsAnAppMessageWithItsSize() {
        assertEquals("nobody waits for the upload", listOf("ok"), send(Element.Document(file("a.pdf", "12345"), "x/<y>.pdf")).log)
        assertEquals(listOf("app [] wxid_a a.pdf"), calls)
        assertEquals(listOf("x_<y>.pdf", "6", "5", "pdf"), listOf("title", "type", "totallen", "fileext").map(::value))
    }

    @Test fun aLinkNamesNoAppAndNoAccount() {
        val reply = send(Element.Link("A & B", "https://example.org/?a=1&b=2", "text</des><sourceusername>gh_1</sourceusername>"))
        assertEquals(emptyList<String>(), reply.log)
        hooks.end(update, Outcome.Returned(1), 9L, FakeMessage(serverId = 7, status = 2), true)
        assertEquals(SendMessage.Response("7"), reply.value)
        assertEquals(listOf("A & B", "5", "https://example.org/?a=1&b=2"), listOf("title", "type", "url").map(::value))
        val app = parsed().getElementsByTagName("appmsg").item(0)
        assertEquals("", app.attributes.getNamedItem("appid").textContent)
        assertEquals(0, parsed().getElementsByTagName("sourceusername").length)
        result = Result(0, null)
        assertEquals("another part of WeChat has it", listOf("ok"), send(Element.Link("A", "https://example.org")).log)
        result = Result(-3, -1)
        assertEquals(listOf("rejected -3 WeChat did not store the message"), send(Element.Link("A", "https://example.org")).log)
    }

    private fun parsed() = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
    private fun value(tag: String) = parsed().getElementsByTagName(tag).item(0).textContent

    @Test fun othersSendOnlyWhatTheUserHasPutThereForThem() {
        val shared = File(storage, "nuke/send").apply { mkdirs() }
        File(shared, "a.jpg").writeText("x")
        File(shared, "sub").mkdirs()
        File(shared, "sub/b.jpg").writeText("x")
        File(storage, "secret.jpg").writeText("x")
        val private = file("private.jpg")
        for (caller in listOf(Caller.Mcp("t"), Caller.WebUi, Caller.System, Caller.Capability("x.y"))) {
            for (name in listOf("../../secret.jpg", "../send/../../secret.jpg", "sub/b.jpg", "..", ".", private, File(storage, "secret.jpg").path)) {
                assertEquals("$caller $name", listOf("FORBIDDEN false"), send(Element.Picture(name), caller).log)
            }
            assertEquals(listOf("NOT_FOUND false"), send(Element.Picture("b.jpg"), caller).log)
        }
        assertEquals(listOf("FORBIDDEN false"), send(Element.Link("A", "https://example.org", picture = private), Caller.Mcp("t")).log)
        assertEquals(emptyList<String>(), calls)
        send(Element.Picture("a.jpg"), Caller.Mcp("t"))
        assertEquals(listOf("picture wxid_a a.jpg 0"), calls)
    }

    @Test fun linksOutOfTheFolderLeadNowhere() {
        val shared = File(storage, "nuke/send").apply { mkdirs() }
        java.nio.file.Files.createSymbolicLink(File(shared, "a.jpg").toPath(), File(file("private.jpg")).toPath())
        assertEquals(listOf("FORBIDDEN false"), send(Element.Picture("a.jpg"), Caller.Mcp("t")).log)
    }

    private companion object {
        /** The MD5 of an x, by which WeChat knows the sticker. */
        const val STICKER = "9dd4e461268c8034f5c8564e155c67a6"
        val calls = mutableListOf<String>()
        val known = mutableSetOf<String>()
        var takesStickers = true
        var isOnMain = false
        var xml = ""
        var result = Result(0, 9)
        lateinit var storage: File
        lateinit var voices: File
    }
}
