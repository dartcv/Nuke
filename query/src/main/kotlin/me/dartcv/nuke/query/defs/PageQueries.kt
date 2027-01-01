package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** Pages of WeChat that can be opened from anywhere, as its own shortcuts on the home screen do. */
@QueryGroup("page")
object PageQueries {
    object Scan : HostClass("com.tencent.mm.plugin.scanner.ui.BaseScanUI")
    object PayCode : HostClass("com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI")
    object Services : HostClass("com.tencent.mm.plugin.mall.ui.MallIndexUIv2")
    object Moments : HostClass("com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI")
    object Favorites : HostClass("com.tencent.mm.plugin.fav.ui.FavoriteIndexUI")
}
