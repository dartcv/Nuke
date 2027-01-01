package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** What kind of device WeChat takes the phone for. */
@QueryGroup("device")
object DeviceQueries {
    /**
     * Whether this is a foldable of the one maker that a system property gives away. WeChat asks it together with the checks
     * for the other makers, and one yes is enough. The property is also read by a method that lists device facts as JSON.
     */
    object IsFoldable : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.ui")
        matcher {
            modifiers = Modifier.PUBLIC or Modifier.STATIC
            returnType = "boolean"
            paramCount = 0
            usingStrings("ro.os_foldable_screen_support")
        }
    })

    /**
     * Asks the server whether a device of this brand and model may log in as a tablet beside a phone; known by the path of
     * the request. It is a suspend function, so a boxed Boolean is an answer that came at once.
     */
    object MayLogInAsTablet : MethodQuery(version = 1, {
        matcher {
            returnType = "java.lang.Object"
            paramTypes("java.lang.String", "java.lang.String", "kotlin.coroutines.Continuation")
            usingEqStrings("/cgi-bin/micromsg-bin/checkloginaspad")
        }
    })
}
