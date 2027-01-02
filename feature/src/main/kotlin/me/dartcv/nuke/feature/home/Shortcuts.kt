package me.dartcv.nuke.feature.home

import android.app.Activity
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Process
import me.dartcv.nuke.capability.spec.conversation.MarkRead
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

/**
 * Where the user can go at once, in the order of all menus. A feature that offers them names each [page] and MarkRead in
 * @Optional, and the queries of [chooseChat] in @Requires.
 */
enum class Shortcut(internal val title: Int, internal val icon: String, internal val page: HostClass? = null) {
    SCAN(R.string.option_home_quick_button_entries_scan, "outlined_scan", PageQueries.Scan),
    PAY(R.string.option_home_quick_button_entries_pay, "outlined_wechatpay", PageQueries.PayCode),
    SERVICES(R.string.option_home_quick_button_entries_services, "outlined_wallet", PageQueries.Services),
    MOMENTS(R.string.option_home_quick_button_entries_moments, "outlined_moment", PageQueries.Moments),
    CHANNELS(R.string.option_home_quick_button_entries_channels, "outlined_finder_icon", PageQueries.Channels),
    MINI_PROGRAMS(R.string.option_home_quick_button_entries_mini_programs, "outlined_miniprogram", PageQueries.MiniPrograms),
    FAVORITES(R.string.option_home_quick_button_entries_favorites, "outlined_favorites", PageQueries.Favorites),
    CARDS(R.string.option_home_quick_button_entries_cards, "outlined_cards_offers", PageQueries.Cards),
    STICKERS(R.string.option_home_quick_button_entries_stickers, "outlined_sticker", PageQueries.Stickers),
    SEARCH(R.string.option_home_quick_button_entries_search, "outlined_search", PageQueries.Search),
    CHAT(R.string.option_home_quick_button_entries_chat, "outlined_chats"),
    ADD_FRIEND(R.string.option_home_quick_button_entries_add_friend, "outlined_add_friends", PageQueries.AddFriend),
    QR_CODE(R.string.option_home_quick_button_entries_qr_code, "outlined_qr_code", PageQueries.QrCode),
    LABELS(R.string.option_home_quick_button_entries_labels, "outlined_tag", PageQueries.Labels),
    MARK_READ(R.string.option_home_quick_button_entries_mark_read, "outlined_done2"),
    WECHAT_SETTINGS(R.string.option_home_quick_button_entries_wechat_settings, "outlined_setting", PageQueries.Settings),
    SETTINGS(R.string.option_home_quick_button_entries_settings, "outlined_tool"),
    RESTART(R.string.option_home_quick_button_entries_restart, "outlined_refresh_svg"),
    STOP(R.string.option_home_quick_button_entries_stop, "outlined_close2"),
}

/** Those of [chosen] that this WeChat has. */
internal fun FeatureScope.shortcuts(chosen: Set<Shortcut>): List<Shortcut> = Shortcut.entries.filter { it in chosen && has(it) }

private fun FeatureScope.has(shortcut: Shortcut): Boolean =
    shortcut.page?.let(queries::isAvailable) ?: (shortcut != Shortcut.MARK_READ || isAvailable(MarkRead))

internal fun FeatureScope.open(shortcut: Shortcut) {
    when (shortcut) {
        Shortcut.CHAT -> chooseChat()
        Shortcut.MARK_READ -> markAllRead()
        Shortcut.SETTINGS -> ui.openSettings()
        Shortcut.RESTART -> restartWeChat()
        Shortcut.STOP -> stopWeChat()
        else -> ui.activity?.let {
            it.startActivity(Intent(it, queries.clazz(shortcut.page!!)).apply { if (shortcut == Shortcut.SCAN) putExtra("key_enable_multi_code", true) })
        }
    }
}

/** An entry that the user has written as "name=class of a page of WeChat". */
internal class OwnEntry(val name: String, val page: String) {
    companion object {
        /** Null for a line that is none. */
        fun of(line: String): OwnEntry? {
            val name = line.substringBefore('=', "").trim()
            val page = line.substringAfter('=').trim()
            return if (name.isNotEmpty() && '.' in page && PAGE.matches(page)) OwnEntry(name, page) else null
        }

        private val PAGE = Regex("[A-Za-z_][\\w$]*(\\.[A-Za-z_][\\w$]*)+")
    }
}

internal fun FeatureScope.open(entry: OwnEntry) {
    val activity = ui.activity ?: return
    try {
        activity.startActivity(Intent().setClassName(activity.packageName, entry.page))
    } catch (_: ActivityNotFoundException) {
        ui.toast(R.string.notice_home_quick_button_missing, entry.name)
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
    endProcesses(activity)
}

/** The same, and Android opens WeChat anew once its process is gone. */
private fun FeatureScope.restartWeChat() {
    val activity = ui.activity ?: return
    val start = activity.packageManager.getLaunchIntentForPackage(activity.packageName)?.component ?: return
    activity.startActivity(Intent.makeRestartActivityTask(start))
    endProcesses(activity)
}

private fun endProcesses(activity: Activity) {
    val own = Process.myPid()
    val processes = activity.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
    for (process in processes) if (process.uid == Process.myUid() && process.pid != own) Process.killProcess(process.pid)
    Process.killProcess(own)
}
