package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The two players that show a video of Moments on the whole screen. */
@QueryGroup("moments_player")
object MomentsPlayerQueries {
    /** A tap on the video that opened out of the timeline, which closes it. The only field of the receiver is the player. */
    object Tap : MethodQuery(version = 1, { matcher { named("onSingleTapConfirmed", "ui.flexible.FlexibleAnimationUIC\$gestureDetector\$1") } })

    /** The same for the one that opens from other pages. */
    object PageTap : MethodQuery(version = 1, { matcher { named("onSingleTapConfirmed", "ui.SnsOnlineVideoActivity\$4") } })

    /** Closes the first player. */
    object Close : MethodQuery(version = 1, { matcher { named("runExitAnimation", "ui.flexible.FlexibleAnimationUIC") } })

    /** The view with its buttons and the bar, which it hides while it opens. */
    @DependsOn(Close::class)
    object Controls : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Close)
            type = "android.view.View"
            addReadMethod { named("onAnimationStart", "ui.flexible.FlexibleAnimationUIC\$runEnterAnimation\$1\$onPreDraw\$1") }
        }
    })
}
