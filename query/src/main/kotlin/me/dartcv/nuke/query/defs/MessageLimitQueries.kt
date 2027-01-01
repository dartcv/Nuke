package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** How many messages can be selected, and how many chats they can be sent to. */
@QueryGroup("message_limit")
object MessageLimitQueries {
    /** Selects a message or takes it from the selection: its id, and whether that was done. The only such method that knows the limit. */
    object Toggle : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramTypes("com.tencent.mm.plugin.msg.MsgIdTalker")
            usingNumbers(100)
        }
    })

    /** The selected ones, the only set of its type there. */
    @DependsOn(Toggle::class)
    object Selected : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Toggle)
            type = "java.util.concurrent.CopyOnWriteArraySet"
        }
    })

    /** Let the user select everything up to here, or show that this were too many: one upwards, one downwards. */
    object SelectUpTo : MethodsQuery(version = 1, 2..2, {
        matcher {
            declaredClass { usingStrings("MicroMsg.ChatItemQuickSelectComponent") }
            modifiers = Modifier.FINAL
            returnType = "void"
            paramTypes("boolean")
            usingNumbers(100)
        }
    })

    /** The page that asks for several contacts; its intent tells how many at most. */
    object ContactPage : HostMethod("com.tencent.mm.ui.mvvm.MvvmContactListUI", "void onCreate(android.os.Bundle)")

    /** Whether the older page for the target of a message has as many as it allows, about which it then tells the user. */
    object IsFull : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.mm.ui.transmit.SelectConversationUI"
            returnType = "boolean"
            paramTypes("boolean")
            usingStrings("max_limit_num")
        }
    })
}
