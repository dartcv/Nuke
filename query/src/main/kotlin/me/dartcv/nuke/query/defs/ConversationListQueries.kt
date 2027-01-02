package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/**
 * The conversations on the main screen. WeChat has two views for them, a ListView and a RecyclerView, and its server chooses one.
 * Both show what the same class loads, in rows that the same class fills.
 */
@QueryGroup("conversation_list")
object ConversationListQueries {
    private const val CLASSIC = "com.tencent.mm.ui.conversation.ConversationListView"
    private const val RECYCLER = "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView"

    /** The main screen; null while there is none. */
    object MainScreen : HostMethod("com.tencent.mm.ui.LauncherUI", "static com.tencent.mm.ui.LauncherUI getInstance()")

    /** Opens a chat over it: with whom, what else to give to the chat, and whether it comes with a movement. */
    object OpenChat : HostMethod("com.tencent.mm.ui.LauncherUI", "void startChatting(java.lang.String, android.os.Bundle, boolean)")

    object ClassicView : HostClass(CLASSIC)
    object RecyclerView : HostClass(RECYCLER)

    /** Puts a view above the rows, behind the headers that are there. The ListView has this from Android. */
    object AddRecyclerHeader : HostMethod(RECYCLER, "void addHeaderView(android.view.View)")

    /**
     * Takes a header out of the adapter of the RecyclerView; the view has a method for it too, which does nothing. Gets the hash
     * code of the header, and whether to tell of this change alone. Anchored on the line it logs.
     */
    object RemoveRecyclerHeader : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("long", "boolean")
            usingEqStrings("[removeHeader] notifyDataSetChanged")
        }
    })

    /** Both views override it, and get every touch here before their rows do. */
    object ClassicTouch : HostMethod(CLASSIC, "boolean dispatchTouchEvent(android.view.MotionEvent)")
    object RecyclerTouch : HostMethod(RECYCLER, "boolean dispatchTouchEvent(android.view.MotionEvent)")

    /** Reads a page of conversations from the database: from what is asked for makes the page. Anchored on a line it logs. */
    object LoadPage : MethodQuery(version = 1, { matcher { usingEqStrings("getConvList: may getContact error, size mismatch") } })

    /** Whether a conversation that is new or has changed belongs into the list; asked before each single change of the list. */
    @DependsOn(LoadPage::class)
    object Belongs : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(LoadPage)
            returnType = "boolean"
            paramCount = 1
        }
    })

    /** The id of the conversation that an entry of the list stands for: its only text without a parameter. */
    @DependsOn(Belongs::class)
    object EntryId : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.parametersOf(Belongs)[0]
            returnType = "java.lang.String"
            paramCount = 0
        }
    })

    /** Fills a row: its position, the holder of its views, the entry and the conversation. Anchored on a line it logs. */
    object BindRow : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            usingStrings("[getView] position=", " isTalkRoomTopPlace=")
        }
    })

    /** The number of unread messages that the first tab shows. Its class has the numbers of all conversations. Anchored on the line it logs. */
    object TotalUnread : MethodQuery(version = 1, {
        matcher {
            returnType = "int"
            usingStrings("getTotalUnread totalUnread:%s")
        }
    })

    /** Has the tabs of the main screen ask for that number again. Anchored on the name of the task. */
    object UpdateUnread : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.mm.ui.MainTabUI"
            paramCount = 0
            usingEqStrings("setConversationTagUnread")
        }
    })

    /** Which of two entries comes first; WeChat sorts the loaded ones by it. */
    @DependsOn(EntryId::class)
    object CompareEntries : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(EntryId)
            name = "compareTo"
            returnType = "int"
            paramTypes("java.lang.Object")
        }
    })

    /**
     * Whether that many pinned conversations are enough to fold them up; the code of each view has it. When they are not, WeChat
     * unfolds them by itself. Anchored on the line that its caller logs.
     */
    object EnoughToFold : MethodsQuery(version = 1, 1..2, {
        matcher {
            returnType = "boolean"
            paramTypes("int")
            addCaller { usingStrings("checkIfShowFoldItem, ifShow:") }
        }
    })

    /** Loads everything anew; the adapter of each view has it. Anchored on the line that both log. */
    object Reload : MethodsQuery(version = 1, 1..2, {
        matcher {
            returnType = "void"
            paramCount = 0
            usingStrings("forceResetAllData")
        }
    })
}
