package me.dartcv.nuke.capability.impl.message

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SilkTest {
    private val header = "#!SILK_V3".toByteArray()
    private val packet = byteArrayOf(3, 0, 7, 8, 9)

    @Test fun theLengthIsThatOfThePackets() {
        val voice = Silk.read(byteArrayOf(2) + header + packet + packet)!!
        assertEquals(40, voice.lengthMs)
        assertArrayEquals(byteArrayOf(2) + header + packet + packet, voice.bytes)
    }

    @Test fun filesOfOtherProgramsGetWeChatsMarkAndLoseTheirEnd() {
        val voice = Silk.read(header + packet + byteArrayOf(-1, -1))!!
        assertArrayEquals(byteArrayOf(2) + header + packet, voice.bytes)
        assertEquals("a packet that is cut off", 20, Silk.read(header + packet + byteArrayOf(9, 0, 1))!!.lengthMs)
    }

    @Test fun aVoiceEndsAfterAMinute() {
        val long = (1..3_100).fold(java.io.ByteArrayOutputStream().apply { write(header) }) { out, _ -> out.apply { write(packet) } }.toByteArray()
        assertEquals(60_000, Silk.read(long)!!.lengthMs)
    }

    @Test fun otherFilesAreNone() {
        assertNull(Silk.read(byteArrayOf()))
        assertNull(Silk.read("#!AMR\n".toByteArray()))
        assertNull("no packets", Silk.read(header))
    }

    private fun resample(rate: Int, channels: Int, samples: ShortArray, limit: Int = Int.MAX_VALUE): List<Int> {
        val out = mutableListOf<Int>()
        val resampler = Resampler(rate, channels) { out += it.toInt(); out.size < limit }
        // In two parts, as a decoder gives them.
        val half = samples.size / channels / 2 * channels
        if (resampler.add(half) { samples[it] }) resampler.add(samples.size - half) { samples[half + it] }
        return out
    }

    @Test fun samplesBecomeTheMeanOfTheirTime() {
        assertEquals(listOf(1, 2, 3, 4), resample(16_000, 1, shortArrayOf(1, 2, 3, 4)))
        assertEquals(listOf(15, 35), resample(32_000, 1, shortArrayOf(10, 20, 30, 40)))
        assertEquals(listOf(10, 10, 20, 20), resample(8_000, 1, shortArrayOf(10, 20)))
        assertEquals("both channels", listOf(20, -5), resample(16_000, 2, shortArrayOf(10, 30, 0, -10)))
        assertEquals(16_000, resample(44_100, 1, ShortArray(44_101) { 100 }).size)
        assertEquals(setOf(100), resample(44_100, 1, ShortArray(44_101) { 100 }).toSet())
        assertEquals("no more than wanted", 3, resample(16_000, 1, ShortArray(9), limit = 3).size)
    }
}
