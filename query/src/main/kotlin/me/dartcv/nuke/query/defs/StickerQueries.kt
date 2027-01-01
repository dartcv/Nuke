package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import org.luckypray.dexkit.query.enums.StringMatchType

/** The user's own stickers and the two games among them. */
@QueryGroup("stickers")
object StickerQueries {
    /** How many single stickers the user may keep, of what WeChat's server sets. */
    object Limit : MethodQuery(version = 1, {
        matcher {
            returnType = "int"
            paramCount = 0
            addUsingString("CustomEmojiMaxSize", StringMatchType.Equals)
        }
    })

    /** A tap on something in the panel of stickers: the view, its context, the place and what is there. Anchored on what it logs. */
    object Tap : MethodQuery(version = 1, {
        matcher {
            paramTypes("android.view.View", "android.content.Context", "int", null)
            usingStrings("MicroMsg.EmojiPanelClickListener", "onClick: ")
        }
    })

    /** Gives one of the faces of a game, by chance. Of the class that logs the limit it has got from the server, and the only one there that reads a sticker from the database. */
    object Throw : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("CustomEmojiMaxSize") }
            returnType = STICKER
            paramTypes(STICKER)
            addInvoke { name = "moveToPosition" }
        }
    })

    /** The hash of its file, by which WeChat knows a sticker. */
    object Md5 : HostMethod("com.tencent.mm.api.IEmojiInfo", "String getMd5()")

    /** The name of its file, such as dice_1.png for a face of a game. */
    object Name : HostMethod("com.tencent.mm.api.IEmojiInfo", "String getName()")

    /**
     * Reads the head of a sticker in WeChat's own format: into the last argument go the number of pictures, two sides, and the time for
     * each picture. All that draws such a sticker asks here first and takes other answers than 0 for a broken file.
     */
    object ReadHead : HostMethod("com.tencent.mm.plugin.gif.MMWXGFJNI", "int nativeGetOption(long, byte[], int, int[])")

    private const val STICKER = "com.tencent.mm.storage.emotion.EmojiInfo"
}
