package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** WeChat's decoder for its voices, which Android cannot play. It decodes a file that it gets as a whole. */
@QueryGroup("voice")
object VoiceQueries {
    /** The samples per second that go with the first byte of a file, and a 0. */
    object Rate : HostMethod(CODEC, "static int SilkGetEncSampleRate(byte[], long)")

    /** The rate, the file, its size and a 0; gives a handle or 0. */
    object Open : HostMethod(CODEC, "static long SilkDecInit(int, byte[], int, long)")

    /** Decodes the next 20 ms: where the samples of 16 bits go, how many there are, and the handle. Positive while there is more, 0 with the last. */
    object Decode : HostMethod(CODEC, "static int SilkDoDec(byte[], short, long)")
    object Close : HostMethod(CODEC, "static int SilkDecUnInit(long)")

    private const val CODEC = "com.tencent.mm.modelvoice.MediaRecorder"
}
