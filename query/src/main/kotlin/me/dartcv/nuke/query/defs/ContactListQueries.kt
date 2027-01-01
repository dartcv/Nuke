package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** Where WeChat names the user's friends and groups, beside the conversations of the main screen. */
@QueryGroup("contact_list")
object ContactListQueries {
    private const val LIST = "com.tencent.mm.plugin.mvvmlist.MvvmList"
    private const val COUNT = "com.tencent.mm.ui.contact.ContactCountView"

    /** Makes what the address book shows of all entries that it has loaded: sorts them and says where a new letter begins. */
    object Addresses : HostMethod("com.tencent.mm.ui.contact.address.AddressLiveList", "java.util.List *(java.util.List)")

    /** Has such a list load everything anew: the list, a configuration, and 1 to take the list's own instead of it. */
    object RefreshAddresses : HostMethod(LIST, "static void *($LIST, *, int, Object)")

    /** Gets what one part of the search found. Anchored on what it logs when that is nothing but an error. */
    object Found : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramCount = 1
            usingStrings("MicroMsg.FTS.BaseNativeFTSUIUnit", "onSearchError: type=%d | errorCode=%d | originQuery=%s")
        }
    })

    /** Announces a message, with a sound or without: itself, the conversation, the text, the type and two more. Anchored on what it logs. */
    object Notify : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = "void"
            usingStrings("jacks dealNotify, talker:%s, msgtype:%d, tipsFlag:%d, isRevokeMesasge:%B content:%s")
        }
    })

    /** Shows how many friends there are, or groups, at the end of their list. */
    object CountMeasured : HostMethod(COUNT, "void onMeasure(int, int)")

    /** Has it show a number that WeChat does not count. */
    object SetCount : HostMethod(COUNT, "void setFixedContactCount(int)")
}
