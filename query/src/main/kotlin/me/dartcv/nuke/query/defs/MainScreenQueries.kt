package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** What surrounds the conversations on the main screen. */
@QueryGroup("main_screen")
object MainScreenQueries {
    /** Has the pages of the four tabs side by side, and scrolls to the one that it shows. */
    object Pager : HostClass("com.tencent.mm.ui.base.CustomViewPager")

    /** The bar at the bottom. Its one child has a view for each of the four tabs, with the place of the tab as its tag. */
    object TabBar : HostClass("com.tencent.mm.ui.LauncherUIBottomTabView")

    /** Shows or hides the line that tells of WeChat on a computer. Anchored on the error that it logs when it comes too early. */
    object SetDeviceBanner : MethodQuery(version = 1, {
        matcher {
            paramTypes("int")
            usingEqStrings("MicroMsg.OtherOnlineBanner", "isViewInitialized() should not be false!")
        }
    })

    /** Brings that line up to date, and answers whether it is shown. */
    @DependsOn(SetDeviceBanner::class)
    object UpdateDeviceBanner : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(SetDeviceBanner)
            returnType = "boolean"
            paramCount = 0
        }
    })

    /**
     * How many pixels the user has to pull down the conversations before the page with the recent mini programs opens: a fifth of
     * its height. Anchored on that, and on the line that its caller logs when the user lets go.
     */
    object OpenLimit : MethodQuery(version = 1, {
        matcher {
            returnType = "int"
            paramCount = 0
            usingNumbers(0.2f)
            addCaller { usingStrings("checkOpen moveUp:%b offset:%d openLimit:%d") }
        }
    })
}
