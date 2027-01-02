package me.dartcv.nuke.feature.media

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.VoiceQueries
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Plays one file at a time for the user alone. WeChat's voices need [VoiceQueries]. Any thread; waits for the disk. */
internal class SoundPlayer(private val scope: FeatureScope) {
    private var player: MediaPlayer? = null

    /** What was decoded for Android to play. */
    private val decoded = File(scope.folder, "playing.wav")

    /** Gives the length in ms. */
    @Synchronized
    fun play(file: File): Int {
        stop()
        val silk = silkOf(file)
        val player = MediaPlayer()
        try {
            player.setDataSource(if (silk == null) file.path else decoded.apply { writeBytes(wave(silk)) }.path)
            player.setOnCompletionListener(::ended)
            player.prepare()
            player.start()
        } catch (e: Exception) {
            player.release()
            // Nearly every kind of exception is among those for a file that it does not know.
            throw e as? IOException ?: IOException("Android cannot play it", e)
        }
        this.player = player
        return player.duration
    }

    @Synchronized
    fun stop() {
        player?.release()
        player = null
        decoded.delete()
    }

    @Synchronized
    private fun ended(which: MediaPlayer) {
        if (which === player) stop()
    }

    private fun wave(silk: ByteArray): ByteArray {
        val queries = listOf(VoiceQueries.Rate, VoiceQueries.Open, VoiceQueries.Decode, VoiceQueries.Close)
        if (!queries.all { scope.isAvailable(it) }) throw IOException("WeChat's decoder is not there")
        val (rateOf, open, decode, close) = queries.map(scope.queries::method)
        val rate = Members.invoke(rateOf, null, silk.copyOf(1), 0L) as Int
        val handle = Members.invoke(open, null, rate, silk, silk.size, 0L) as Long
        if (handle == 0L) throw IOException("WeChat's decoder did not start")
        try {
            val count = rate * PACKET_MS / 1000
            // WeChat gives it more room than the samples need, too.
            val samples = ByteArray(8 * count)
            val all = ByteArrayOutputStream()
            for (packet in 0 until MAX_PACKETS) {
                val code = Members.invoke(decode, null, samples, count.toShort(), handle) as Int
                if (code >= 0) all.write(samples, 0, 2 * count)
                if (code <= 0) break
            }
            if (all.size() == 0) throw IOException("WeChat's decoder does not know it")
            return wave(all.toByteArray(), rate)
        } finally {
            Members.invoke(close, null, handle)
        }
    }

    companion object {
        private const val PACKET_MS = 20

        /** Five minutes; WeChat's own voices have one. */
        private const val MAX_PACKETS = 15_000
        private const val MAX_SILK = 4L shl 20
        private const val HEADER = "#!SILK_V3"

        /** WeChat's mark before the header, which its decoder wants. */
        private const val MARK: Byte = 2

        /** [file] as WeChat's decoder takes it; null when it is none of WeChat's voices. */
        private fun silkOf(file: File): ByteArray? {
            if (file.length() > MAX_SILK) return null
            val bytes = file.readBytes()
            return when {
                bytes.startsWith(HEADER, 0) -> byteArrayOf(MARK) + bytes
                bytes.startsWith(HEADER, 1) -> bytes
                else -> null
            }
        }

        private fun ByteArray.startsWith(text: String, at: Int) = size >= at + text.length && text.indices.all { this[at + it] == text[it].code.toByte() }

        /** In ms; null when Android does not know either. */
        fun lengthOf(file: File): Int? {
            silkOf(file)?.let { return PACKET_MS * packets(it) }
            val about = MediaMetadataRetriever()
            return try {
                about.setDataSource(file.path)
                about.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull()
            } catch (_: RuntimeException) {
                // So it tells of a file that it does not know.
                null
            } finally {
                about.release()
            }
        }

        /** Each starts with its size; other programs end the file with one of -1. */
        private fun packets(silk: ByteArray): Int {
            var at = 1 + HEADER.length
            var count = 0
            while (at + 2 <= silk.size) {
                val next = at + 2 + (silk[at].toInt() and 0xff) + ((silk[at + 1].toInt() and 0xff) shl 8)
                if (next == at + 2 || next > silk.size) break
                at = next
                count++
            }
            return count
        }

        /** [samples] of 16 bits and one channel as a file. */
        internal fun wave(samples: ByteArray, rate: Int): ByteArray = ByteBuffer.allocate(44 + samples.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + samples.size).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(rate).putInt(2 * rate).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(samples.size).put(samples)
        }.array()
    }
}
