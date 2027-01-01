package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The bar below a chat, in which the user writes. */
@QueryGroup("chat_input")
object ChatInputQueries {
    private const val BAR = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
    private const val TOOLS = "com.tencent.mm.pluginsdk.ui.chat.AppPanel"

    /** Told once for each chat that is opened, with the id of the conversation. */
    object SetPeer : HostMethod(BAR, "void setUserName(String)")

    /** What stands in the bar while it is empty; WeChat has nothing there in most chats. */
    object SetHint : HostMethod(BAR, "void setHint(CharSequence)")

    /** The field that the user writes in, whose class differs. */
    object Editor : HostMethod(BAR, "* getToSendEt()")

    /** Puts a text into the field in place of what is there, with WeChat's own smileys drawn. */
    object SetText : HostMethod(BAR, "void setLastText(String)")

    /** Puts a message above the bar, to be quoted by what the user sends next; the second argument is the part of its text that is meant, or null. */
    @DependsOn(MessageQueries.Insert::class)
    object Quote : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = BAR
            returnType = "boolean"
            paramTypes(context.parametersOf(MessageQueries.Insert)[0], null)
        }
    })

    /** The button in the field that writes down what the user says. All that shows it asks here, and does without it for null. */
    object SpeechButton : HostMethod(BAR, "android.view.View getV2TBtnLayout()")

    /** The id of the message that the bar is about to quote, or 0. */
    object QuotedId : HostMethod(BAR, "long getLastQuoteMsgId()")

    /** Shows or hides the quote above the field; when the second argument is true it also forgets it. Anchored on what it logs. */
    object ShowQuote : MethodQuery(version = 1, {
        matcher {
            declaredClass = BAR
            returnType = "void"
            paramTypes("boolean", "boolean")
            usingStrings("handleQuoteMsgFillingFrom")
        }
    })

    /** Tells the other side that the user writes, speaks or has stopped doing so. Anchored on what it logs. */
    object SendTyping : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("int")
            usingStrings("doDirectSend disable send typing, return!")
        }
    })

    /**
     * A touch of the field: the chat goes to its newest message, which it loads first when the user is far back. Takes the view
     * and the touch, which may be null. Anchored on the name under which its class logs.
     */
    object Touched : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.ChattingFooterEventImpl") }
            returnType = "void"
            paramTypes("android.view.View", "android.view.MotionEvent")
        }
    })

    /** Works out which tools the panel behind the plus button has. Anchored on what it logs. */
    object ListTools : MethodQuery(version = 1, {
        matcher {
            declaredClass = TOOLS
            usingStrings("roomEnable:%s, hideRoomLive:%s")
        }
    })

    /** Where the panel has its switches, each an object with one boolean; off is what the kind of chat does not get. A class with many fields and hardly a method. */
    object ToolSwitches : FieldQuery(version = 1, {
        matcher {
            declaredClass = TOOLS
            type {
                fieldCount(20, 60)
                methodCount(1, 10)
            }
        }
    })

    /** Gives a button of the bar the name that it has in WeChat's statistics, when the bar is made and when the button changes. The only method with these types. */
    object NameButton : MethodQuery(version = 1, {
        matcher {
            declaredClass = BAR
            returnType = "void"
            paramTypes("android.view.View", "java.lang.String")
        }
    })
}
