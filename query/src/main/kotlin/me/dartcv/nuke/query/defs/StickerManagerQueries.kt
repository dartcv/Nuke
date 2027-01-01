package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The page where the user manages the stickers that were added one by one. */
@QueryGroup("sticker_manager")
object StickerManagerQueries {
    object Page : HostClass("com.tencent.mm.plugin.emoji.ui.EmojiCustomUI")

    /** Builds the grid and the bar at the bottom. */
    object InitView : HostMethod("com.tencent.mm.plugin.emoji.ui.EmojiCustomUI", "void initView()")
}
