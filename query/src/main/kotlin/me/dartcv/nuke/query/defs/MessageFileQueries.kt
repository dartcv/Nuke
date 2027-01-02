package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** The files that belong to messages: voices, pictures, videos, stickers and documents. */
@QueryGroup("message_file")
object MessageFileQueries {
    /** Opens a file of WeChat's own file system, which may keep it inside of another one. The only static method of its package with these types. */
    object Open : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.vfs")
        matcher {
            modifiers = Modifier.STATIC
            returnType = "java.io.InputStream"
            paramTypes("java.lang.String")
        }
    })

    /**
     * Makes the key of a file from the message, which of its files is meant, and the name that the message has for it. Its class also
     * reads such a key from the text c2c://.
     */
    @DependsOn(MessageQueries.Insert::class)
    object Key : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("c2c://") }
            paramTypes(context.parametersOf(MessageQueries.Insert)[0], null, "java.lang.String")
        }
    })

    /** The path of the file that a key stands for: the key, then other values for parts of it, each of which a bit of the last number leaves out. */
    @DependsOn(Key::class)
    object Path : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = "java.lang.String"
            paramTypes(
                context.returnTypeOf(Key), context.parametersOf(Key)[1], "java.lang.String", "java.lang.Boolean", "java.lang.String", "boolean",
                "int", "java.lang.Object",
            )
        }
    })

    /** The path of the best version of a picture that is on this phone. Anchored on what it logs without a message. */
    object PicturePath : MethodQuery(version = 1, { matcher { usingStrings("[getBigPicPath] msg is null.") } })

    /** Gives the store of pictures. */
    @DependsOn(PicturePath::class)
    object Pictures : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = context.ownerOf(PicturePath)
            paramCount = 0
        }
    })

    /** What WeChat knows about the sticker of a message. */
    @DependsOn(MessageQueries.Insert::class)
    object Sticker : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = "com.tencent.mm.storage.emotion.EmojiInfo"
            paramTypes(context.parametersOf(MessageQueries.Insert)[0])
        }
    })

    /**
     * The path of a copy of a sticker that everybody can read, as its own file is encrypted. WeChat makes the copy when there is none yet;
     * when it cannot, there is only the path. Anchored on what it logs. WeChat's decoder itself refused the sticker on a phone with a hot
     * patch, so its parameters are nothing to rely on.
     */
    object StickerPath : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.mm.storage.emotion.EmojiInfo"
            returnType = "java.lang.String"
            paramCount = 0
            usingStrings("getDecryptPath decrypt %s")
        }
    })

    /** Shows a picture, whose path its intent has, over the whole screen. */
    object PicturePage : HostClass("com.tencent.mm.ui.tools.ShowImageUI")

    private const val WXGF = "com.tencent.mm.plugin.gif.MMWXGFJNI"

    /** From the picture format of WeChat's own, which nothing else can read, to a GIF. */
    object ToGif : HostMethod(WXGF, "static byte[] nativeWxamToGif(byte[])")

    /** The same to a still picture. The numbers are only for its statistics. */
    object ToPicture : HostMethod(WXGF, "static byte[] wxam2PicBuf(byte[], int, int)")
}
