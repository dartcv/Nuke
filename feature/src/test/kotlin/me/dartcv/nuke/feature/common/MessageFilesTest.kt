package me.dartcv.nuke.feature.common

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

class MessageFilesTest {
    private val files = MessageFiles(FakeScope(FakeFiles.queries))

    @Before fun reset() = FakeFiles.all.clear()

    private fun given(path: String, content: String) = Unit.also { FakeFiles.all[path] = content.toByteArray(Charsets.ISO_8859_1) }
    private fun find(type: Int, content: String = "", path: String? = "x") = files.of(StoredMessage(TableMessage(type, content, field_imgPath = path)))
    private fun MessageFile.content() = ByteArrayOutputStream().also(::copyTo).toString("ISO-8859-1")

    @Test fun aVoiceIsLeftAsItIs() {
        given("AUDIO/x", "\u0002#!SILK_V3 sound")
        given("AUDIO/y", "#!AMR\n")
        val silk = find(StoredMessage.VOICE)!!
        assertEquals(listOf("silk", "\u0002#!SILK_V3 sound"), listOf(silk.type.extension, silk.content()))
        assertEquals("amr", find(StoredMessage.VOICE, path = "y")?.type?.extension)
        assertNull("not loaded", find(StoredMessage.VOICE, path = "z"))
    }

    @Test fun picturesOfWeChatsOwnFormatAreConverted() {
        given("PICTURE/x", "wxgf1")
        given("STICKER/x", "wxgf2")
        given("STICKER/y", "RIFF1234WEBP...")
        assertEquals(listOf("png", "\u0089PNG\r\n\u001a\nwxgf1"), find(StoredMessage.PICTURE)!!.let { listOf(it.type.extension, it.content()) })
        assertEquals(listOf("gif", "GIF89awxgf2"), find(StoredMessage.STICKER)!!.let { listOf(it.type.extension, it.content()) })
        assertEquals("webp", find(StoredMessage.STICKER, path = "y")?.type?.extension)
    }

    @Test fun aStickerNeedsACopyThatCanBeRead() {
        assertNull("WeChat tells where it would be", find(StoredMessage.STICKER))
        given("STICKER/x", "GIF89a...")
        assertEquals("GIF89a...", files.ofSticker(FakeFiles.Sticker("STICKER/x"))?.content())
    }

    @Test fun halfAVideoIsNone() {
        given("VIDEO/x", "12345")
        val video = "<msg><videomsg length=\"%d\"/></msg>"
        assertEquals("12345", find(StoredMessage.VIDEO, video.format(5))?.content())
        assertThrows(IOException::class.java) { find(StoredMessage.VIDEO, video.format(6))?.content() }
        assertEquals("own ones may not tell", "12345", find(StoredMessage.VIDEO)?.content())
    }

    @Test fun aDocumentHasAName() {
        given("FILE/null", "text")
        fun message(type: Int, kind: Int) =
            StoredMessage(TableMessage(type, "a:\n<msg><appmsg><title>Plan &amp; more.PDF</title><type>$kind</type><appattach><totallen>4</totallen></appattach></appmsg></msg>", "1@chatroom"))
        val file = files.of(message(StoredMessage.FILE, 6))!!
        assertEquals(listOf("Plan & more.PDF", "text"), listOf(file.name, file.content()))
        assertEquals(listOf(true, false), listOf(6, 5).map { files.mayHave(message(StoredMessage.APP, it)) })
    }

    @Test fun strangeXmlIsNotRead() {
        assertNull(StoredMessage(TableMessage(49, "<!DOCTYPE a [<!ENTITY b \"b\">]><msg>&b;</msg>")).xml)
        assertNull(StoredMessage(TableMessage(49, "<msg>")).xml)
        assertNull(StoredMessage(TableMessage(49, "text")).xml)
    }
}
