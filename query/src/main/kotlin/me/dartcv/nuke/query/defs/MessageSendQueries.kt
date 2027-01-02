package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** Sending files: pictures, videos, stickers and voices. Those of other kinds are app messages, for which [MessageQueries] has SendApp. */
@QueryGroup("message_send")
object MessageSendQueries {
    /** Gives WeChat's object for a service by the interface that it is known by. Anchored on the name that it checks itself under. */
    object Service : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.Class")
            usingStrings("calling getService(...)")
        }
    })

    /**
     * Sends a picture: a context, whom to, its path, 1 to leave it as it is or 0 for a smaller copy, two texts that it does not read, and
     * what the message answers. Known by these parameters in the service that logs all that it sends.
     */
    object SendPicture : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.SendMsgMgr", "send: parse app msg content return null") }
            paramTypes(CONTEXT, TEXT, TEXT, "int", TEXT, TEXT, null)
        }
    })

    /**
     * Sends a video: a context, whom to, its path, that of a picture of it, two numbers, two flags and two texts, all of which may be
     * empty. Of the same service.
     */
    object SendVideo : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.SendMsgMgr", "send: parse app msg content return null") }
            paramTypes(CONTEXT, TEXT, TEXT, TEXT, "int", "int", "boolean", "boolean", TEXT, TEXT)
        }
    })

    /** Takes the file at a path among the stickers, without showing it in the panel, and gives its name there or null. Known by its types and its package. */
    object AddSticker : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.feature.emoji")
        matcher {
            returnType = TEXT
            paramTypes(CONTEXT, TEXT)
        }
    })

    /** Sends a sticker: a context, whom to, and its name. False when there is none. Of the same service. */
    @DependsOn(AddSticker::class)
    object SendSticker : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(AddSticker)
            returnType = "boolean"
            paramTypes(CONTEXT, TEXT, TEXT)
        }
    })

    /** Makes the entry for a new voice of the user's own, for whom and with what its name starts, and gives the name. Anchored on what it logs. */
    object NewVoice : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = TEXT
            paramTypes(TEXT, TEXT)
            usingStrings("startRecord insert voicestg success")
        }
    })

    /**
     * Makes the message of a new voice whose file is there: its name, its length in ms, what the message counts as, the message it answers
     * and its origin. [MessageQueries.NewVoiceUpload] then sends it. Anchored on what it logs.
     */
    object FinishVoice : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = "boolean"
            paramTypes(TEXT, "int", "int", null, TEXT)
            usingStrings("insert voice msg result:%s msgQuoteId:%s")
        }
    })

    /**
     * Where the file of a voice is or is to be: a key that may be the empty one of its class, its name, and two flags, both true to write
     * there. Without the first one WeChat does not make the folder. Anchored on what it logs.
     */
    object VoicePath : MethodQuery(version = 1, { matcher { usingStrings("[f10]getVoiceFullPath, businessType: ") } })

    /** Writes a file of WeChat's own file system from the start. The only static method of its package with these types. */
    object Create : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.vfs")
        matcher {
            modifiers = Modifier.STATIC
            returnType = "java.io.OutputStream"
            paramTypes(TEXT)
        }
    })

    /** WeChat's encoder for voices: the rate of the samples, bits per second, how much effort to make, and a 0; gives a handle or 0. */
    object OpenEncoder : HostMethod(CODEC, "static long SilkEncInit(int, int, int, long)")

    /** Encodes 20 ms: the samples, their size in bytes, where the result goes, its size, a flag and the handle. 0 for success. The first result starts with the file's header. */
    object Encode : HostMethod(CODEC, "static int SilkDoEnc(byte[], short, byte[], short[], boolean, long)")
    object CloseEncoder : HostMethod(CODEC, "static int SilkEncUnInit(long)")

    private const val CODEC = "com.tencent.mm.modelvoice.MediaRecorder"
    private const val CONTEXT = "android.content.Context"
    private const val TEXT = "java.lang.String"
}
