package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.VoiceQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SoundPlayerTest {
    /** Each packet of 3 bytes becomes 20 ms of the sound that its first byte says. */
    @Suppress("UNUSED_PARAMETER")
    object Codec {
        var file = ByteArray(0)
        var closed = 0
        private var next = 0

        @JvmStatic fun rate(start: ByteArray, a: Long): Int = if (start.contentEquals(byteArrayOf(2))) 1000 else 0
        @JvmStatic fun open(rate: Int, file: ByteArray, size: Int, a: Long): Long {
            Codec.file = file.copyOf(size)
            next = 10
            return 7
        }
        @JvmStatic fun decode(out: ByteArray, samples: Short, handle: Long): Int {
            if (next >= file.size) return -1
            out.fill(file[next + 2], 0, 2 * samples)
            next += 5
            return if (next < file.size) 1 else 0
        }
        @JvmStatic fun close(handle: Long): Int = 0.also { closed++ }
    }

    private fun codec(name: String) = Codec::class.java.declaredMethods.single { it.name == name }
    private val scope = FakeScope(
        mapOf(VoiceQueries.Rate to codec("rate"), VoiceQueries.Open to codec("open"), VoiceQueries.Decode to codec("decode"), VoiceQueries.Close to codec("close")),
    )

    private fun file(content: String) = File(scope.folder, "voice").apply { writeBytes(content.toByteArray(Charsets.ISO_8859_1)) }

    @Test fun aVoiceOfWeChatsIsDecodedForAndroid() {
        for (mark in listOf("\u0002", "")) {
            SoundPlayer(scope).play(file("$mark#!SILK_V3\u0003\u0000abc\u0003\u0000xyz"))
            val wave = ByteBuffer.wrap(File(scope.folder, "playing.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("two packets of 20 samples", 44 + 2 * 20 * 2, wave.capacity())
            assertEquals(listOf(1000, 2000), listOf(wave.getInt(24), wave.getInt(28)))
            assertEquals("ax", "${wave.get(44).toInt().toChar()}${wave.get(83 + 1).toInt().toChar()}")
        }
        assertEquals(2, Codec.closed)
    }

    @Test fun withoutTheDecoderItIsSaid() {
        assertThrows(IOException::class.java) { SoundPlayer(FakeScope()).play(file("\u0002#!SILK_V3\u0001\u0000a")) }
    }

    @Test fun theLengthOfAVoiceIsThatOfItsPackets() {
        assertEquals(40, SoundPlayer.lengthOf(file("\u0002#!SILK_V3\u0003\u0000abc\u0001\u0000x")))
        assertEquals("other programs end it with -1", 20, SoundPlayer.lengthOf(file("#!SILK_V3\u0001\u0000a\u00ff\u00ff")))
        assertEquals("the last one is cut off", 20, SoundPlayer.lengthOf(file("#!SILK_V3\u0001\u0000a\u0005\u0000a")))
        assertEquals("Android does not know it", null, SoundPlayer.lengthOf(file("something else")))
    }
}
