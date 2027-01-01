package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** What a group message needs so that chosen members are told that somebody mentioned them. */
@QueryGroup("mention")
object MentionQueries {
    /** Merges a node into the source of a message before it is stored: its message, the XML node, and whether to tell listeners. */
    object MergeMsgSourceNode : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramCount = 3
            usingEqStrings("(?s)<alnode[^>]*>.*?</alnode>")
        }
    })
}
