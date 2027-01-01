package me.dartcv.nuke.feature.home

import android.app.ActivityManager
import android.content.Intent
import android.os.Process
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PageQueries

// What entries on the main screen do. All on the main thread.

/** Where the user can go at once. Those with a [page] need its query, and the chat the ones of [chooseChat]. */
internal enum class Shortcut(val title: Int, val icon: String, val page: HostClass? = null) {
    SCAN(R.string.option_home_quick_button_entries_scan, "outlined_scan", PageQueries.Scan),
    PAY(R.string.option_home_quick_button_entries_pay, "outlined_wechatpay", PageQueries.PayCode),
    SERVICES(R.string.option_home_quick_button_entries_services, "outlined_wallet", PageQueries.Services),
    MOMENTS(R.string.option_home_quick_button_entries_moments, "outlined_moment", PageQueries.Moments),
    FAVORITES(R.string.option_home_quick_button_entries_favorites, "outlined_favorites", PageQueries.Favorites),
    CHAT(R.string.option_home_quick_button_entries_chat, "outlined_chats"),
    SETTINGS(R.string.option_home_quick_button_entries_settings, "outlined_setting"),
}

/** Whether this WeChat has what [shortcut] opens. */
internal fun FeatureScope.has(shortcut: Shortcut): Boolean = shortcut.page?.let(queries::isAvailable) ?: true

internal fun FeatureScope.open(shortcut: Shortcut) {
    val page = shortcut.page
    when {
        page != null -> ui.activity?.let { it.startActivity(Intent(it, queries.clazz(page)).apply { if (shortcut == Shortcut.SCAN) putExtra("key_enable_multi_code", true) }) }
        shortcut == Shortcut.CHAT -> chooseChat()
        else -> ui.openSettings()
    }
}

/** Lets the user choose a conversation and opens its chat. Needs MainScreen and OpenChat of [ConversationListQueries]. */
internal fun FeatureScope.chooseChat() {
    ui.dialog {
        DialogContent(
            title = Strings.get(R.string.home_choose_chat),
            peers = PeerChoice(official = true),
            buttons = listOf(DialogButton(Strings.get(R.string.web_cancel)), DialogButton(Strings.get(R.string.home_open), isMain = true) { openChat(peers.single()) }),
        )
    }
}

/** Opens the chat with [id] over the main screen; nothing happens while there is none. */
internal fun FeatureScope.openChat(id: String) {
    val screen = Members.invoke(queries.method(ConversationListQueries.MainScreen), null) ?: return
    Members.invoke(queries.method(ConversationListQueries.OpenChat), screen, id, null, true)
}

/** Ends all processes of WeChat. Android starts those again that receive messages. */
internal fun FeatureScope.stopWeChat() {
    val activity = ui.activity ?: return
    activity.finishAndRemoveTask()
    val own = Process.myPid()
    val processes = activity.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
    for (process in processes) if (process.uid == Process.myUid() && process.pid != own) Process.killProcess(process.pid)
    Process.killProcess(own)
}
