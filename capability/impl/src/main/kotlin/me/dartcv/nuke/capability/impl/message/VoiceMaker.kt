package me.dartcv.nuke.capability.impl.message

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageSendQueries
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

/** Makes a voice of any sound: Android decodes it, WeChat's own encoder for what is spoken into it does the rest. */
internal class VoiceMaker(private val queries: QueryResults) {
    /** Throws an IOException when [file] has no sound that Android knows, or once [isCanceled]. May take a few seconds. */
    fun make(file: File, isCanceled: () -> Boolean): Silk {
        if (file.length() < MAX_SILK) Silk.read(file.readBytes())?.let { return it }
        return Encoder().use { encoder ->
            decode(file) { sample ->
                if (isCanceled()) throw IOException("Nobody waits for the voice any more")
                encoder.add(sample)
            }
            encoder.finish()
        } ?: throw IOException("The file has no sound")
    }

    private inner class Encoder : AutoCloseable {
        private val handle = Members.invoke(queries.method(MessageSendQueries.OpenEncoder), null, Resampler.TARGET, BITS_PER_SECOND, EFFORT, 0L) as Long
        private val out = ByteArrayOutputStream()
        private val samples = ByteArray(2 * Resampler.TARGET * Silk.PACKET_MS / 1000)
        private val packet = ByteArray(2 * samples.size)
        private val size = ShortArray(1)
        private var filled = 0
        private var packets = 0

        init {
            if (handle == 0L) throw IOException("WeChat's encoder did not start")
        }

        /** False when the voice is as long as it can be. */
        fun add(sample: Short): Boolean {
            samples[filled++] = sample.toByte()
            samples[filled++] = (sample.toInt() shr 8).toByte()
            if (filled == samples.size) encode()
            return packets < Silk.MAX_PACKETS
        }

        private fun encode() {
            samples.fill(0, filled)
            filled = 0
            val code = Members.invoke(queries.method(MessageSendQueries.Encode), null, samples, samples.size.toShort(), packet, size, false, handle) as Int
            if (code != 0) throw IOException("WeChat's encoder failed with $code")
            out.write(packet, 0, size[0].toInt())
            packets++
        }

        fun finish(): Silk? {
            if (filled > 0) encode()
            return Silk.read(out.toByteArray())
        }

        override fun close() {
            if (handle != 0L) Members.invoke(queries.method(MessageSendQueries.CloseEncoder), null, handle)
        }
    }

    /** Gives the samples of the first sound in [file] to [put] until that wants no more. */
    private fun decode(file: File, put: (Short) -> Boolean) {
        val source = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source.setDataSource(file.path)
            val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                ?: throw IOException("The file has no sound")
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec.configure(format, null, null, 0)
            codec.start()
            run(source, codec, put)
        } catch (e: IllegalStateException) {
            // So MediaCodec tells of sound that it cannot read.
            throw IOException("Android cannot read the sound", e)
        } finally {
            codec?.release()
            source.release()
        }
    }

    private fun run(source: MediaExtractor, codec: MediaCodec, put: (Short) -> Boolean) {
        val info = MediaCodec.BufferInfo()
        var resampler: Resampler? = null
        var isFed = false
        while (true) {
            val input = if (isFed) -1 else codec.dequeueInputBuffer(WAIT_US)
            if (input >= 0) {
                val size = source.readSampleData(checkNotNull(codec.getInputBuffer(input)), 0)
                isFed = size < 0
                codec.queueInputBuffer(input, 0, size.coerceAtLeast(0), source.sampleTime.coerceAtLeast(0), if (isFed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                source.advance()
            }
            val output = codec.dequeueOutputBuffer(info, WAIT_US)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = codec.outputFormat
                val isShort = !format.containsKey(MediaFormat.KEY_PCM_ENCODING) || format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT
                if (!isShort) throw IOException("Android gives the sound in a form that is not read here")
                resampler = Resampler(format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT), put)
            }
            if (output < 0) continue
            val samples = checkNotNull(codec.getOutputBuffer(output)).apply { position(info.offset).limit(info.offset + info.size) }
            val values = samples.order(ByteOrder.nativeOrder()).asShortBuffer()
            val goesOn = checkNotNull(resampler).add(values.remaining(), values::get)
            codec.releaseOutputBuffer(output, false)
            if (!goesOn || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    private companion object {
        /** As WeChat has them where it encodes a sound that was not spoken into it. */
        const val BITS_PER_SECOND = 16_000
        const val EFFORT = 4

        const val WAIT_US = 10_000L

        /** Far more than a voice has; what is larger is some other sound. */
        const val MAX_SILK = 1L shl 20
    }
}
