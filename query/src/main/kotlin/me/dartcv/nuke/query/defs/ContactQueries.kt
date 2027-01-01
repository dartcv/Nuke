package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** What WeChat does to friends when the user asks for it. */
@QueryGroup("contact")
object ContactQueries {
    /**
     * Deletes a friend: the id, whether the messages go too, and whether it is a complaint. Its class is the part of WeChat for this.
     * Anchored on the line it logs.
     */
    object Delete : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("java.lang.String", "boolean", "boolean")
            usingStrings("delete contact %s isClearRecord:%s")
        }
    })

    /** Told how the server answered that: the id, 0 when the friend is deleted, and whether the messages go too. Anchored on the line it logs. */
    object Deleted : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("java.lang.String", "int", "boolean")
            usingStrings("handel delete contact username:%s, getEncryptUsername:%s ret:%d, isClearRecord:%s")
        }
    })

    /** Where the user names a new label after choosing friends for it. */
    object LabelPage : HostClass("com.tencent.mm.plugin.label.ui.ContactEditLabel")

    /**
     * Makes the request that accepts somebody who wants to be a friend: a number for that, their id, the ticket of their request, where
     * they found the user, the group they come from, what they may see, labels and one more. Anchored on its check of that number.
     */
    object NewAcceptance : MethodQuery(version = 1, {
        matcher {
            name = "<init>"
            usingStrings("This NetSceneVerifyUser init MUST use opcode == MM_VERIFYUSER_VERIFYOK")
        }
    })

    /** Gives a friend a name of the user's own, here and on the server: the friend as WeChat's object and the name. Known by its types, in the class of [ConversationQueries.MuteFriend]. */
    @DependsOn(ConversationQueries.MuteFriend::class)
    object SetRemark : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(ConversationQueries.MuteFriend)
            modifiers = Modifier.STATIC
            returnType = "void"
            paramTypes(context.parametersOf(ConversationQueries.MuteFriend)[0], "java.lang.String")
        }
    })

    /** The two pages, old and new, on which the user asks somebody to be a friend or accepts that. */
    object RequestPage : HostMethod("com.tencent.mm.plugin.profile.ui.SayHiWithSnsPermissionUI", "void onCreate(android.os.Bundle)")
    object NewRequestPage : HostMethod("com.tencent.mm.plugin.profile.ui.SayHiWithSnsPermissionUI3", "void onCreate(android.os.Bundle)")
}
