package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The menu that a long press on a conversation in the list opens. Anchored on the tag that both parts log with. */
@QueryGroup("conversation_menu")
object ConversationMenuQueries {
    /** Fills the menu. Its class has the id of the conversation in its only text that can change. */
    object Create : MethodQuery(version = 1, {
        matcher {
            name = "onCreateContextMenu"
            usingStrings("MicroMsg.ConversationLongClickListener")
        }
    })

    /** Told which item was tapped. */
    object Select : MethodQuery(version = 1, {
        matcher {
            name = "onMMMenuItemSelected"
            usingStrings("MicroMsg.ConversationLongClickListener")
        }
    })
}
