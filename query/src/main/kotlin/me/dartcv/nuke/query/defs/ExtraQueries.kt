package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** Web views of WeChat and its mini programs. */
@QueryGroup("webview")
object WebViewQueries {
    /**
     * Loads an address into one of xweb's web views. The base class and the SDK class of the Pinenut engine both have it;
     * the third class that WeKit names no longer exists in WeChat 8.0.81.
     */
    object XWebViewLoadUrl : HostMethod("com.tencent.xweb.WebView", "void loadUrl(java.lang.String)")
    object PSSdkLoadUrl : HostMethod("com.tencent.xweb.pinus.sdk.WebView", "void loadUrl(java.lang.String)")
}

/** Places and methods that only the tools for looking at WeChat use. */
@QueryGroup("debug")
object DebugQueries {
    /** Opens a database of WeChat with its password; the seventh argument is not kept anywhere else. */
    object OpenDatabase : HostMethod(
        "com.tencent.wcdb.database.SQLiteDatabase",
        "static com.tencent.wcdb.database.SQLiteDatabase openDatabase(java.lang.String, byte[], com.tencent.wcdb.database.SQLiteCipherSpec, " +
            "com.tencent.wcdb.database.SQLiteDatabase\$CursorFactory, int, com.tencent.wcdb.DatabaseErrorHandler, int)",
    )

    /** The header of WeChat's page "About WeChat"; its click makes the text that people send with reports. */
    object AboutHeader : HostClass("com.tencent.mm.plugin.setting.ui.setting.SettingsAboutMMHeaderPreference")

    /** The listener behind that header. Its class mentions the header by the name that the inner class had. */
    object DebugInfoClick : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.plugin.setting.ui.setting")
        matcher {
            name = "onClick"
            usingEqStrings(
                "com/tencent/mm/plugin/setting/ui/setting/SettingsAboutMMHeaderPreference\$1",
                "android/view/View\$OnClickListener",
                "onClick",
            )
        }
    })

    /** The only setter of a text view's text; used for a moment to catch what the click makes. */
    object SetText : HostMethod("android.widget.TextView", "void setText(java.lang.CharSequence)")
}

/** The talk room of a group, which WeChat uses for walkie-talkie and calls. */
@QueryGroup("talkroom")
object TalkRoomQueries {
    /** Enters a talk room: its id and the scene. Anchored on what it logs. */
    object Enter : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("java.lang.String", "int")
            usingEqStrings("enterTalkRoom %s scene %d")
        }
    })

    /** The object that has that talk room open. */
    @DependsOn(Enter::class)
    object Server : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.PUBLIC or Modifier.STATIC
            paramCount = 0
            returnType = context.ownerOf(Enter)
        }
    })

    /** Leaves the talk room that is open. Anchored on both lines it logs. */
    @DependsOn(Enter::class)
    object Exit : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Enter)
            returnType = "void"
            paramCount = 0
            usingStrings("exitTalkRoom", "exitTalkRoom: has exited")
        }
    })
}
