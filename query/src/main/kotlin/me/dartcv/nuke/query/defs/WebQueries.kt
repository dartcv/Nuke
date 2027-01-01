package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** Web pages in WeChat. */
@QueryGroup("web")
object WebQueries {
    private const val PAGE = "com.tencent.mm.plugin.webview.ui.tools.WebViewUI"

    /**
     * Starts an activity of one of WeChat's plugins: the context, the plugin, the class, the intent and so on. Web pages and articles
     * open through it. Anchored on what it logs.
     */
    object OpenPage : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            usingEqStrings("start activity, need try load plugin[%B], entry:%s")
        }
    })

    /**
     * Gets the server's answer about a page that is to open, with the address to load: the one asked for, or that of a warning. The
     * address asked for is the first text among the arguments, the answer the second last. Anchored on what it logs.
     */
    object PageAnswer : MethodQuery(version = 1, {
        matcher { usingEqStrings("WebView-Trace onSceneEnd, reqUrl: %s, respUrl:%s errType: %d, errCode: %d, reason: %d") }
    })

    /**
     * Asked for everything that a web page or an article loads: the web view, the request, and a bundle or null. Returns what the page
     * gets instead, or null to load it. Not on the main thread. Anchored on what it logs.
     */
    object PageRequest : MethodQuery(version = 1, {
        matcher {
            paramCount = 3
            usingEqStrings("get resoutce type is iframe : %d, start geta8key", "shouldInterceptRequest, url = ")
        }
    })

    object Create : HostMethod(PAGE, "void onCreate(android.os.Bundle)")
    object ShowMenuButton : HostMethod(PAGE, "void showOptionMenu(boolean)")
    object ShowMenuButtonOf : HostMethod(PAGE, "void showOptionMenu(int, boolean)")

    /** Hides or shows entries of the menu because the page asks for it. Anchored on what it logs. */
    object ChangeMenu : MethodQuery(version = 1, {
        matcher {
            name = "run"
            usingEqStrings("setMenuItemsVisible, actionCode = ")
        }
    })
}
