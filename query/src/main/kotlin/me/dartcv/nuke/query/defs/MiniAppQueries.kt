package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** Mini programs and mini games, which run in processes of their own. */
@QueryGroup("mini_app")
object MiniAppQueries {
    /** WeChat's own switch for the full-screen ads before a mini program starts. Anchored on what it logs. */
    object SplashAds : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramCount = 0
            usingEqStrings("canShowAppBrandAd, command value:%s")
        }
    })

    /**
     * Every call of WeChat by the JavaScript of a mini program arrives here: the name of the function, its arguments as JSON, private
     * ones, the number of the callback, whether it comes from another thread, and the JavaScript engine. Anchored on what it logs.
     */
    object Invoke : MethodQuery(version = 1, {
        matcher {
            returnType = "java.lang.String"
            usingEqStrings("invokeHandler, api: %s not support")
        }
    })

    /** Answers such a call: the number of the callback, the answer as JSON, the engine or null. Anchored on what it logs. */
    @DependsOn(Invoke::class)
    object Answer : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Invoke)
            usingEqStrings("callback but get NULL JsRuntime, callbackId:%d")
        }
    })

    /** Whether a mini program runs with WeChat's console for developers, by its id. Anchored on the key of the setting. */
    object ConsoleShown : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramTypes("java.lang.String")
            usingEqStrings("_AppDebugEnabled")
        }
    })

    /** Shows the page with the name and the icon while a mini program loads. Anchored on what it logs. */
    object LoadingPage : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramCount = 0
            usingEqStrings("showSplash[AppBrandSplashAd], appId:%s, splash:%s")
        }
    })

    /** Fills what the JavaScript of a mini program knows from its start as `__wxConfig`. Anchored on the keys. */
    object StartConfig : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("org.json.JSONObject")
            usingEqStrings("isIsolateContext", "supportInvokeWithAppId", "version")
        }
    })

    /** What the function getSystemInfo answers. Anchored on its keys. */
    object SystemInfo : MethodQuery(version = 1, {
        matcher {
            returnType = "java.util.Map"
            paramCount = 1
            usingEqStrings("benchmarkLevel", "pixelRatio", "statusBarHeight", "version")
        }
    })

    /** Whether an entry of the menu is shown, and whether it can be used. */
    object EntryState : ClassQuery(version = 1, {
        matcher {
            superClass("java.lang.Enum")
            usingEqStrings("HIDDEN", "SHOW_CLICKABLE", "SHOW_UNCLICKABLE")
        }
    })

    /** Decide it: for sending to a friend, for copying the link, and for the small tools. */
    @DependsOn(EntryState::class)
    object EntryStates : MethodsQuery(version = 1, 2..4, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = context.className(EntryState)
            paramCount = 2
        }
    })

    /** Runs scripts of a mini program from its package: the service, the JavaScript engine and so on. Anchored on what it logs. */
    object RunScripts : MethodQuery(version = 1, {
        matcher { usingEqStrings("batchInjectUsrJsFiles start assemble requests, appId:%s, key:%s, paths.size:%d") }
    })

    /** The same for the text of one script. */
    object RunScript : MethodQuery(version = 1, {
        matcher { usingEqStrings("MicroMsg.JsValidationInjectorWC", "hy: service is null! abort") }
    })
}
