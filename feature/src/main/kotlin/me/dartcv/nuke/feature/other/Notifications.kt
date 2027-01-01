package me.dartcv.nuke.feature.other

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.friendsNow
import me.dartcv.nuke.feature.common.groupsNow
import me.dartcv.nuke.feature.common.isUncertain
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.NotificationQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Puts buttons under WeChat's notifications of messages, to answer and to mark as read, and gives the chosen conversations notification
 * channels of their own, whose sound the user sets in Android. Those of the process that waits for news while the main one is gone stay as they are.
 */
@Feature(id = "other.notifications", category = Category.OTHER, hotToggle = true)
@Requires(
    queries = [NotificationQueries.Item::class, MessageQueries.Application::class],
    capabilities = [SendMessage::class, MarkRead::class, ListFriends::class, ListGroups::class],
)
object Notifications : FeatureEntry {
    val reply = boolOption(true)
    val markRead = boolOption(true)
    val channels = peerListOption()
    val androidSettings = actionOption()

    private const val REPLY = "me.dartcv.nuke.notification.REPLY"
    private const val READ = "me.dartcv.nuke.notification.READ"
    private const val TALKER = "talker"
    private const val ID = "id"
    private const val TEXT = "text"
    private const val MAX_TEXT = 2000

    /** WeChat's own permission, which only its own processes have: no other app can send the broadcasts below. */
    private const val OWN_PERMISSION = "com.tencent.mm.permission.MM_MESSAGE"

    /** WeChat's channel for the hours in which the user wants no sound. */
    private const val QUIET = "message_dnd_mode_channel_id"

    // The flag is for Android 13 and later; before, the permission keeps other apps out.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun FeatureScope.install() {
        val context = queries.method(MessageQueries.Application).invoke(null) as Context
        val own = Channels(this, context)
        val receiver = Taps(this, context)
        val filter = IntentFilter(REPLY).apply { addAction(READ) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, OWN_PERMISSION, null, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter, OWN_PERMISSION, null)
        }
        onClose {
            context.unregisterReceiver(receiver)
            own.close()
        }
        own.choose()
        config.onChange(own::choose)
        before(NotificationQueries.Item) {
            val talker = args[1] as String? ?: return@before
            if (Conversations.peerOf(talker) == null) return@before
            val notification = args[2] as Notification? ?: return@before
            val builder = Notification.Builder.recoverBuilder(context, notification)
            // Without a name on it nobody can know to whom the answer goes.
            if (config[reply] && isNamed(notification, context)) builder.addAction(replyAction(context, notification, args[0] as Int, talker))
            if (config[markRead]) {
                builder.addAction(action(notification, R.string.feature_other_notifications_read, tap(context, READ, args[0] as Int, talker, PendingIntent.FLAG_IMMUTABLE)).build())
            }
            if (notification.channelId != QUIET) own.idFor(talker, notification.channelId)?.let(builder::setChannelId)
            args[2] = builder.build()
        }
        onTap(androidSettings) {
            ui.activity?.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }

    /** WeChat puts its own name there when the user does not want to see details. */
    private fun isNamed(notification: Notification, context: Context): Boolean {
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        return !title.isNullOrEmpty() && title != context.applicationInfo.loadLabel(context.packageManager).toString()
    }

    private fun replyAction(context: Context, notification: Notification, id: Int, talker: String): Notification.Action {
        // Android writes the text into the intent.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return action(notification, R.string.feature_other_notifications_answer, tap(context, REPLY, id, talker, mutable))
            .addRemoteInput(RemoteInput.Builder(TEXT).setLabel(Strings.get(R.string.feature_other_notifications_answer)).build())
            .setAllowGeneratedReplies(false)
            // Nobody else answers from the lock screen.
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAuthenticationRequired(true) }
            .build()
    }

    private fun action(notification: Notification, text: Int, tap: PendingIntent) = Notification.Action.Builder(notification.smallIcon, Strings.get(text), tap)

    private fun tap(context: Context, action: String, id: Int, talker: String, flag: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(action).setPackage(context.packageName).putExtra(TALKER, talker).putExtra(ID, id), PendingIntent.FLAG_UPDATE_CURRENT or flag,
    )

    private class Taps(private val scope: FeatureScope, context: Context) : BroadcastReceiver() {
        private val manager = context.getSystemService(NotificationManager::class.java)

        override fun onReceive(context: Context, intent: Intent) {
            // There a mistake cannot reach WeChat.
            scope.post { handle(intent) }
        }

        private fun handle(intent: Intent) {
            val peer = Conversations.peerOf(intent.getStringExtra(TALKER).orEmpty()) ?: return
            val id = intent.getIntExtra(ID, 0)
            if (intent.action == READ) return markRead(peer, id)
            val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(TEXT)?.toString()?.trim().orEmpty()
            if (text.isEmpty() || text.length > MAX_TEXT) return showAgain(id)
            scope.caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(text))).enqueue { result ->
                when {
                    result is CapResult.Ok -> markRead(peer, id)
                    (result as CapResult.Err).error.isUncertain -> scope.ui.toast(R.string.feature_other_notifications_uncertain).also { showAgain(id) }
                    else -> scope.ui.toast(R.string.feature_other_notifications_failed).also { showAgain(id) }
                }
            }
        }

        private fun markRead(peer: Peer, id: Int) {
            manager.cancel(id)
            scope.caps.newCall(MarkRead, MarkRead.Request(peer)).enqueue {}
        }

        /** The notification waits for an end of the answer until it is shown anew. */
        private fun showAgain(id: Int) {
            val shown = manager.activeNotifications.firstOrNull { it.id == id && it.tag == null }?.notification ?: return
            shown.flags = shown.flags or Notification.FLAG_ONLY_ALERT_ONCE
            manager.notify(id, shown)
        }
    }

    /** One channel for each chosen conversation, made like WeChat's own with the next message there. */
    private class Channels(private val scope: FeatureScope, context: Context) {
        private val manager = context.getSystemService(NotificationManager::class.java)

        @Volatile private var names = emptyMap<String, String>()

        /** Forgets the channels of conversations that are no longer chosen. Android gives one that comes back its old settings. */
        fun choose() {
            val chosen = scope.config[channels]
            remove { it !in chosen }
            if (chosen.isEmpty() || names.keys.containsAll(chosen)) return
            scope.background {
                names = buildMap {
                    (scope.friendsNow() as? CapResult.Ok)?.value?.forEach { put(it.peer.id, it.name) }
                    (scope.groupsNow() as? CapResult.Ok)?.value?.forEach { put(it.peer.id, it.name) }
                }.filterKeys { it in chosen }
            }
        }

        /** Null when the conversation has none. */
        fun idFor(talker: String, usual: String?): String? {
            if (talker !in scope.config[channels]) return null
            val id = PREFIX + talker
            if (manager.getNotificationChannel(id) != null) return id
            val like = manager.getNotificationChannel(usual ?: return null) ?: return null
            val channel = NotificationChannel(id, names[talker]?.ifEmpty { null } ?: return null, like.importance).apply {
                setSound(like.sound, like.audioAttributes)
                vibrationPattern = like.vibrationPattern
                enableVibration(like.shouldVibrate())
                lightColor = like.lightColor
                enableLights(like.shouldShowLights())
                lockscreenVisibility = like.lockscreenVisibility
                group = like.group
            }
            manager.createNotificationChannel(channel)
            return id
        }

        fun close() = remove { true }

        private fun remove(which: (String) -> Boolean) =
            manager.notificationChannels.map { it.id }.filter { it.startsWith(PREFIX) && which(it.removePrefix(PREFIX)) }.forEach(manager::deleteNotificationChannel)

        private companion object {
            const val PREFIX = "nuke:"
        }
    }
}
