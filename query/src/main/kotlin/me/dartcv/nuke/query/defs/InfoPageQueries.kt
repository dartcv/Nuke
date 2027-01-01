package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The page about a person and the one about a group: lists of rows, each with a key that WeChat keeps in its resources. */
@QueryGroup("info_page")
object InfoPageQueries {
    private const val ROWS = "com.tencent.mm.ui.base.preference"

    object PersonPage : HostClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
    object GroupPage : HostClass("com.tencent.mm.chatroom.ui.ChatroomInfoUI")

    /** The settings for one person. Its rows are those of the pages above. */
    object SettingsPage : HostClass("com.tencent.mm.plugin.profile.ui.ProfileSettingUI")

    /** What one member wrote in a group. */
    object MemberMessages : HostClass("com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI")

    /** A person's own posts of Moments. */
    object PersonPosts : HostClass("com.tencent.mm.plugin.sns.ui.SnsUserUI")

    object ChatPage : HostClass("com.tencent.mm.ui.chatting.ChattingUI")

    object NewRow : HostMethod("$ROWS.Preference", "<init>(android.content.Context)")

    /** Takes the key of a row: its only method with a text alone. */
    object SetKey : HostMethod("$ROWS.Preference", "void *(String)")

    /** Shows the rows as they are now. Its class has them, for every such list of WeChat, and is known by the name it logs with. */
    object Refresh : MethodQuery(version = 1, {
        matcher {
            name = "notifyDataSetChanged"
            declaredClass { usingEqStrings("MicroMsg.MMPreferenceAdapter") }
        }
    })

    /** Puts a row at a place among all rows, the hidden ones too, and shows it. */
    @DependsOn(Refresh::class)
    object Insert : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Refresh)
            returnType = "void"
            paramTypes("$ROWS.Preference", "int")
            addInvoke { name = "notifyDataSetChanged" }
        }
    })

    /** Told that the user tapped a row. */
    object Tapped : HostMethod("$ROWS.MMPreference", "void dispatchClick(*, $ROWS.Preference)")
}
