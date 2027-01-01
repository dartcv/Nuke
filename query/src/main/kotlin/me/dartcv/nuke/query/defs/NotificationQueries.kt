package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** What WeChat tells in Android's notifications. */
@QueryGroup("notification")
object NotificationQueries {
    /** About to be shown: its id, the conversation, or null when it is about none, and the notification. All other ways to make one end here. */
    object Item : HostMethod(
        "com.tencent.mm.booter.notification.NotificationItem", "<init>(int, String, android.app.Notification, boolean, int)",
    )
}
