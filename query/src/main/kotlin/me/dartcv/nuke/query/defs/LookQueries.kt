package me.dartcv.nuke.query.defs

import java.lang.reflect.Modifier
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import org.luckypray.dexkit.result.MethodData

/** What WeChat's pages look like. */
@QueryGroup("look")
object LookQueries {
    /** The page on the screen while WeChat starts; it is in the manifest under a class that has this one above it. */
    object StartPage : HostMethod("com.tencent.mm.app.WeChatSplashActivity", "void onCreate(android.os.Bundle)")

    /** The screen as WeChat's resources describe it, with a density of WeChat's own; its class is known by its log tag. */
    object ScreenMetrics : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingEqStrings("MicroMsg.MMDensityManager") }
            returnType = "android.util.DisplayMetrics"
            paramCount = 0
        }
    }) {
        /** There is a static one too, for the metrics of the phone. */
        override fun accepts(method: MethodData): Boolean = !Modifier.isStatic(method.modifiers)
    }
}
