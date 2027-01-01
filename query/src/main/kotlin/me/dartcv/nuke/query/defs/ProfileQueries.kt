package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** What WeChat shows of the user, and the pages on which they write about themself. */
@QueryGroup("profile")
object ProfileQueries {
    object SignaturePage : HostClass("com.tencent.mm.plugin.setting.ui.setting.EditSignatureUI")
    object NamePage : HostClass("com.tencent.mm.plugin.setting.ui.setting.SettingsModifyNameUI")

    /** For the name of a group and for the user's own name in it. */
    object GroupNamePage : HostClass("com.tencent.mm.chatroom.ui.ModRemarkRoomNameUI")

    /**
     * Limits what can be typed into a field of text, or checks it. The object has the field in a WeakReference, and two numbers: the
     * least and the most that it takes. Anchored on what it logs.
     */
    object Limit : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramCount = 0
            usingStrings("MicroMsg.InputTextBoundaryCheck", "edit text view is null")
        }
    })

    /** Hears what is typed as the status and cuts it; the page has the most that it takes. Anchored on what it logs. */
    object StatusTyped : MethodQuery(version = 1, {
        matcher {
            name = "afterTextChanged"
            usingEqStrings("MicroMsg.TextStatus.TextStatusDoWhatActivityV2", "afterTextChanged inputCount:")
        }
    })

    object StatusPage : HostClass("com.tencent.mm.plugin.textstatus.ui.TextStatusDoWhatActivityV2")

    /** The name on the card, a text of WeChat's own. */
    object CardName : HostClass("com.tencent.mm.ui.base.NoMeasuredTextView")

    /** Fills the card with the user's picture, name and id on the last tab. Anchored on its class. */
    object FillCard : MethodQuery(version = 1, {
        matcher {
            declaredClass = "com.tencent.mm.pluginsdk.ui.preference.AccountInfoPreference"
            returnType = "void"
            paramTypes("android.view.View")
        }
    })
}
