package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** What WeChat does to a conversation when the user asks for it in the list or on its page. All take the id of the conversation. */
@QueryGroup("conversation")
object ConversationQueries {
    /** Takes the unread messages of a conversation as read, on this phone. Its class is the storage of the conversations. Anchored on a line it logs. */
    object MarkRead : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            usingStrings("updateUnreadByTalker %s")
        }
    })

    /** Gives that storage, on the part of WeChat that has it: the only method that says so by its type. */
    @DependsOn(MarkRead::class)
    object Storage : MethodQuery(version = 1, { context ->
        matcher {
            returnType = context.ownerOf(MarkRead)
            paramCount = 0
        }
    })

    /** Gives a part of WeChat for its interface: the only method of the kernel that takes just a class. */
    @DependsOn(AccountQueries.Core::class)
    object Part : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(AccountQueries.Core)
            modifiers = Modifier.STATIC
            paramTypes("java.lang.Class")
        }
    })

    /** Tells the server, and through it the user's other devices, what was done, by a number. Anchored on the line it logs. */
    object Tell : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.String", "int")
            usingEqStrings("enterSession %s %s")
        }
    })

    /** Puts a conversation at the top: whether in the list, and whether the server hears of it. Known by what it calls in the storage. */
    @DependsOn(MarkRead::class)
    object Pin : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.String", "boolean", "boolean")
            addInvoke { declaredClass = context.ownerOf(MarkRead); usingStrings("setPlacedTop username = ") }
        }
    })

    /** The opposite of [Pin]. */
    @DependsOn(MarkRead::class)
    object Unpin : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.String", "boolean", "boolean")
            addInvoke { declaredClass = context.ownerOf(MarkRead); usingStrings("unSetPlacedTop conversation failed") }
        }
    })

    /** Takes a conversation off the list until its next message. Anchored on the parent it gets and on what it reports without one. */
    object Hide : MethodQuery(version = 1, { matcher { usingEqStrings("hidden_conv_parent", "#conv_null") } })

    /** Takes a conversation off the list after its messages were deleted, or forgets it when the user has left the group. Anchored on the line it logs. */
    object Drop : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.String")
            usingStrings("doDeleteConv() called talker:")
        }
    })

    /**
     * Deletes the messages of a list of conversations in the background and tells an object when it is done. Anchored on
     * both lines it logs: when it starts and when it has nothing to delete.
     */
    object DeleteMessages : MethodQuery(version = 2, {
        matcher {
            modifiers = Modifier.STATIC
            usingStrings("summerdel deleteMsgByTalker[%s]", "summerdel deleteMsgByTalker is null or empty")
        }
    })

    /** Mutes a friend, given as WeChat's object: that, and whether the server hears of it. Anchored on the line for people of WeCom. */
    object MuteFriend : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            usingStrings("OpenIMModContactMuteOplog username:%s switch add")
        }
    })

    /** The opposite of [MuteFriend]. */
    object UnmuteFriend : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            usingStrings("OpenIMModContactMuteOplog username:%s switch cancel")
        }
    })

    /** Gives the object of a friend by its id, new when asked to, in the storage of the contacts. Known by its types. */
    @DependsOn(MuteFriend::class)
    object Contact : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("MicroMsg.ContactStorage") }
            returnType = context.parametersOf(MuteFriend)[0]
            paramTypes("java.lang.String", "boolean")
        }
    })

    /** Gives that storage, as [Storage] does its own. */
    @DependsOn(Contact::class)
    object Contacts : MethodQuery(version = 1, { context ->
        matcher {
            returnType = context.ownerOf(Contact)
            paramCount = 0
        }
    })

    /**
     * Changes the notifications of a group: a JSON object that says which and how, and a function that gets another with the result.
     * WeChat has it for its assistant. Anchored on the line it logs.
     */
    object GroupNotifications : MethodQuery(version = 1, {
        matcher {
            name = "invoke"
            usingStrings("manage_group_notification_settings: set notification_enabled to ")
        }
    })

    /** What such a function gets its result with. Its class is the interface of the functions with one parameter. */
    @DependsOn(GroupNotifications::class)
    object Answer : MethodQuery(version = 1, { context ->
        matcher {
            name = "invoke"
            modifiers = Modifier.ABSTRACT
            paramCount = 1
            addCaller { descriptor = context.descriptor(GroupNotifications) }
        }
    })
}
