package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The pages behind the tabs at the bottom, beside the first. */
@QueryGroup("tab_page")
object TabPageQueries {
    /**
     * Hides or shows the row with a key, in every page that WeChat makes of rows. Anchored on the Me page, which hides all of its
     * rows with it before it shows those that the user has.
     */
    object HideRow : MethodQuery(version = 1, {
        matcher {
            paramTypes("java.lang.String", "boolean")
            addCaller {
                declaredClass = "com.tencent.mm.ui.MoreTabUI"
                name = "onActivityCreated"
            }
        }
    })
}
