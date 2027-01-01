package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** What the user sees in a chat. */
@QueryGroup("chat_screen")
object ChatScreenQueries {
    private const val AVATAR = "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView"
    private const val TEXT = "com.tencent.mm.ui.widget.MMNeat7extView"

    /** The avatar beside a message. It overrides both methods by which Android tells a view that it can or cannot be seen. */
    object Avatar : HostClass(AVATAR)

    /** Also called when the avatar enters its window and when it leaves it. */
    object AvatarWindowVisibility : HostMethod(AVATAR, "void onWindowVisibilityChanged(int)")
    object AvatarVisibility : HostMethod(AVATAR, "void onVisibilityChanged(android.view.View, int)")

    /** The adapter with the messages of a chat, asked from the view that has their list in it. */
    object ListAdapter : HostMethod("com.tencent.mm.ui.chatting.view.MMChattingListView", "* getBaseAdapter()")

    /** The id of the conversation that a chat is with. Its class is what all parts of one chat share. Anchored on what it logs without one. */
    object Talker : MethodQuery(version = 1, {
        matcher {
            returnType = "java.lang.String"
            paramCount = 0
            usingStrings("getTalker returns null.")
        }
    })

    /**
     * Fills a row with its message, all of it or what has changed: the row, what it shows, its position, its kind, whether it is
     * only a part, and which. Anchored on what it logs.
     */
    object BindRow : MethodQuery(version = 1, { matcher { usingStrings("[onBindView] finish position:") } })

    /** The message in what a row shows, in the part that has it beside the chat. Anchored on how that part writes itself out. */
    @DependsOn(MessageQueries.Insert::class)
    object RowMessage : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("AsyncMsgParams(chattingContext=") }
            type = context.parametersOf(MessageQueries.Insert)[0]
        }
    })

    /** Where what fills a row has the adapter with the messages. Anchored on the name under which the adapter logs. */
    @DependsOn(BindRow::class)
    object RowAdapter : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(BindRow)
            type { usingStrings("MicroMsg.ChattingDataAdapterV3") }
        }
    })

    /** Shows a text in the view that draws those of messages. All other ways to do so lead here. */
    object ShowText : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.mm.ui.widget.MMNeat7extView"
            returnType = "void"
            paramTypes("java.lang.CharSequence", "android.widget.TextView\$BufferType", "java.lang.Boolean")
        }
    })

    /** Puts the sender's name above a message, or takes the line away for null; the first argument is what holds the row's views. */
    object SetName : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.ChattingItem") }
            returnType = "void"
            paramTypes(null, "java.lang.CharSequence")
            invokeMethods {
                add { name = "setEllipsize" }
                add { name = "setText" }
            }
        }
    })

    /** Puts the picture behind a chat into its view, and a black layer over that in dark mode. Anchored on what it logs. */
    object ShowBackground : MethodQuery(version = 1, { matcher { usingStrings("initBackground: info:%s bgId:%s") } })

    /** The view with that picture; the layer is the next view beside it. */
    object Background : HostClass("com.tencent.mm.ui.chatting.ChattingImageBGView")

    /** The view with the text of a message, which is no TextView of Android's but has methods of the same names. */
    object MessageText : HostClass(TEXT)

    /** What such a view shows, and an empty text for none, unlike its hint. */
    object GetText : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.neattextview.textview.view.NeatTextView"
            returnType = "java.lang.CharSequence"
            paramCount = 0
            usingEqStrings("")
        }
    })

    /** The same the other way. With true as the last argument the view leaves the drawing to a TextView of Android's, which knows all spans. */
    object SetText : MethodQuery(version = 1, {
        matcher {
            declaredClass = TEXT
            paramTypes("java.lang.CharSequence", "android.widget.TextView\$BufferType", "java.lang.Boolean")
        }
    })

    /** Gets every touch of a chat's list, before the rows do. */
    object ListTouch : HostMethod("com.tencent.mm.ui.base.MMPullDownView", "boolean dispatchTouchEvent(android.view.MotionEvent)")

    /**
     * Cuts the text of a message that WeChat's server calls spam after two lines, with a link to the rest. How much it cuts is its
     * first argument. Anchored on the name under which it notes the length of what is left.
     */
    object FoldText : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = "void"
            paramCount = 6
            usingStrings(".msgsource.sec_msg_node.clip-len")
        }
    })

    /** Pats whose avatar was tapped twice; true when it did not. Anchored on the name under which its class logs. */
    object PatAvatar : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramTypes("android.view.View")
            usingStrings("MicroMsg.AvatarDoubleClickListener")
        }
    })

    /**
     * Shows what a message quotes, on a page of its own: the chat, the row or null for the bar below, the tapped view, the id and
     * the conversation of the message that quotes, the quote, and two for its statistics. Anchored on what it logs.
     */
    object OpenQuoted : MethodQuery(version = 1, { matcher { usingStrings("handleItemClickEvent,quotedMsg is null!") } })

    /** Finds the message that another quotes; its id is 0 when the phone no longer has it. Anchored on what it logs. */
    object QuotedMessage : MethodQuery(version = 1, { matcher { usingStrings("getQuoteMsgInfo found quotedMsg") } })

    /** Scrolls the chat to the message that another quotes and lights it up. Anchored on what it logs. */
    object GoToQuoted : MethodQuery(version = 1, { matcher { usingStrings("handleItemClickToPositionEvent,quotedMsg is null!") } })

    /** Gives a part of an open chat by the interface that it is known by, or null. Anchored on its complaint about a class that is none. */
    object Part : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.ui.chatting.manager")
        matcher {
            paramTypes("java.lang.Class")
            usingStrings(" is not a interface!")
        }
    })
}
