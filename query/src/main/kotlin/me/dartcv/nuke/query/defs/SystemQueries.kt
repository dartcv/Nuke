package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** WeChat as an app among others: its updates, checks, prompts and what it reads of the phone. */
@QueryGroup("system")
object SystemQueries {
    private const val LOGIN = "com.tencent.mm.plugin.webwx.ui.ExtDeviceWXLoginUI"
    private const val MAPS = "com.tencent.map.geolocation.sapp"

    /** Tinker's own switch. WeChat asks it before it looks for a patch, before it takes one and before it unpacks one. */
    object PatchesEnabled : HostMethod(
        "com.tencent.tinker.loader.shareutil.ShareTinkerInternals",
        "static boolean isTinkerEnableWithSharedPreferences(android.content.Context)",
    )

    /**
     * Deals with the text of a code: the Activity, the text, the mode of the scanner, where the code was seen, the same as the
     * server is told, and so on. Anchored on its log tag and the name of an extra.
     */
    object ReadCode : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes(
                "android.app.Activity", "java.lang.String", "int", "int", "int", "java.lang.String", "int", "int", null, null,
                "android.os.Bundle", "boolean", "int", "boolean", null, null,
            )
            usingEqStrings("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips")
        }
    })

    /** Whether an app that shares or asks for a login has the package name and signature that WeChat knows of it; by a line it logs. */
    object IsAppGenuine : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            usingEqStrings("checkAppSignature get local signature failed")
        }
    })

    /** Sets the brightness for the pages of the payment, which are drawn by a library of their own; -1 is the user's. */
    object PaymentBrightness : HostMethod("com.tencent.kinda.framework.app.KindaPlatformUtil", "void setScreenBrightness(float)")

    /** Fills the page on which the phone allows a login elsewhere. */
    object LoginPage : HostMethod(LOGIN, "void initView()")

    /** Allows it. */
    object LoginButton : HostField(LOGIN, "android.widget.Button *")

    /** Offers to go on with what was watched when WeChat was left; runs later than its caller. Anchored on what it logs. */
    object ShowRecovery : MethodQuery(version = 1, {
        matcher {
            paramCount = 0
            usingEqStrings("MicroMsg.RecoveryHelper", "topActivity == null or isFinishing or isDestroyed", "recoveryObj == null ")
        }
    })

    /** Makes the sheet that offers to send the screenshot just taken; false when there is none to show. Anchored on what it logs. */
    object OfferScreenshot : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramCount = 2
            usingEqStrings("initImageBottomSheet, getTopActivity failed")
        }
    })

    /** The free bytes of the phone, for the warning that covers WeChat. Its class is known by its log tag. */
    object FreeBytes : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingEqStrings("MicroMsg.StorageDisableAlert", "showStorageDisableAlert, dialogShowing = ") }
            returnType = "long"
            paramCount = 0
        }
    })

    /**
     * Holds what WeChat found out about the space at its start: static flags, all false at first. Known by the names of the pages
     * that it does not cover with the warning.
     */
    object StorageState : ClassQuery(version = 1, {
        matcher { usingEqStrings("UIPageFragmentActivity", "LuckyMoneyNewPrepareUI", "RemittanceUI") }
    })

    /** Today's steps by the sensor of this phone, or -1; what is shown and what the server gets. Anchored on what it logs. */
    object TodaySteps : MethodQuery(version = 1, {
        matcher {
            returnType = "long"
            paramCount = 0
            usingEqStrings("get today step from %s todayStep %d")
        }
    })

    /** A place as the location service of Tencent describes it. The service itself is a library that WeChat loads later. */
    object Location : HostClass("$MAPS.TencentLocation")

    /** Hear of every place: the location, an error or 0, and its reason. The interface keeps its name, the classes do not. */
    object LocationReceived : MethodsQuery(version = 1, 3..12, {
        matcher {
            name = "onLocationChanged"
            paramTypes("$MAPS.TencentLocation", "int", "java.lang.String")
            declaredClass { addInterface("$MAPS.TencentLocationListener") }
        }
    })

    /** Turns coordinates of the satellites into those of Chinese maps: latitude and longitude, and where to put the result. */
    object ToChineseMap : HostMethod("$MAPS.TencentLocationUtils", "static boolean wgs84ToGcj02(double[], double[])")

    /** Whether there is a VPN, as WeChat's network found out at the last change; it tells the server at the login. */
    object VpnUsed : HostMethod("com.tencent.mars.comm.MarsPlatformComm", "static boolean isVpnConnected()")

    /**
     * Gives the value of a flag by its name, with a default, for all the ways in which WeChat asks for one; its class is known by
     * its log tag, the method by what it logs.
     */
    object FlagValue : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingEqStrings("MicroMsg.ExptManager") }
            returnType = "java.lang.String"
            paramTypes("java.lang.String", "java.lang.String", "boolean", "boolean")
            usingStrings("V2GetMulitExpt result[")
        }
    })

    /**
     * Opens the page that a link such as `weixin://` names, for (context, link, from the user, two that may be null) and returns
     * whether there is one; known by what it logs.
     */
    object OpenLink : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramCount = 5
            usingEqStrings("MicroMsg.MMURIJumpHandler", "jumpToUIInternal url is null")
        }
    })

    /** Whether WeChat's log goes to Android's as well, that of its native code included. */
    object LogToConsole : HostMethod("com.tencent.mars.xlog.Log", "static void setConsoleLogOpen(boolean)")
}
