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
    object Channels : HostClass("com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI")
    object MiniPrograms : HostClass("com.tencent.mm.plugin.appbrand.ui.AppBrandLauncherUI")
    object Cards : HostClass("com.tencent.mm.plugin.card.ui.v3.CardHomePageV3UI")
    object Stickers : HostClass("com.tencent.mm.plugin.emoji.ui.v3.EmojiStoreV3HomeUI")
    object Search : HostClass("com.tencent.mm.plugin.fts.ui.FTSMainUI")
    object AddFriend : HostClass("com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI")

    /** The user's own code, unless it is asked for somebody else's. */
    object QrCode : HostClass("com.tencent.mm.plugin.setting.ui.setting.SelfQRCodeUI")
    object Labels : HostClass("com.tencent.mm.plugin.label.ui.ContactLabelManagerUI")
    object Settings : HostClass("com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI")
}
