package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** The menu that a long press on a message opens. */
@QueryGroup("message_menu")
object MessageMenuQueries {
    /** Fills the menu, its first argument, for the message that was pressed, whose view is the second. Known by a line it logs. */
    object Create : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramCount = 3
            usingStrings("OnCreateContextMMMenux: position:%s, msgid:%s")
        }
    })

    /**
     * Told which item was tapped. Items that WeChat does not know it passes over, and then puts the selection of text away. The
     * line it logs without a message stands in the menu of public accounts too, which has another name there.
     */
    object Select : MethodQuery(version = 1, {
        matcher {
            name = "onMMMenuItemSelected"
            usingStrings("MicroMsg.ChattingItem", "context item select failed, null dataTag")
        }
    })

    /** The message of the tag that the view has. Known by a line that the class of the tag logs. */
    @DependsOn(MessageQueries.Insert::class)
    object TagMessage : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("getCurrentMsg2 err") }
            modifiers = Modifier.PUBLIC
            returnType = context.parametersOf(MessageQueries.Insert)[0]
            paramCount = 0
        }
    })
}
