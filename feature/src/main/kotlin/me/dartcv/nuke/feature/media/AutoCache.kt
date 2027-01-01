package me.dartcv.nuke.feature.media

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.textAt
import me.dartcv.nuke.feature.common.xml
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Loads documents as they come. WeChat has a setting of its own for pictures and videos. */
@Feature(id = "media.auto_cache", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.LoadDocument::class, MessageQueries.Insert::class, MessageQueries.Update::class, MessageQueries.Application::class])
object AutoCache : FeatureEntry {
    val largestMb = intOption(default = 20, range = 1..1_000)

    /** Otherwise only over networks that cost nothing by the megabyte. */
    val metered = boolOption()

    /** The kind of app message that a document is once its sender has uploaded it all. */
    private const val DOCUMENT = "6"
    private const val RECENT_MS = 10 * 60_000L
    private const val MOST = 200

    @SuppressLint("MissingPermission") // WeChat has it.
    override fun FeatureScope.install() = installWith {
        val app = Members.invoke(queries.method(MessageQueries.Application), null) as Context
        app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
    }

    /** For tests, which have no network. */
    internal fun FeatureScope.installWith(isMetered: () -> Boolean) {
        val asked = LinkedHashSet<String>()

        fun consider(message: StoredMessage) {
            if (!message.isApp || message.isOwn || message.id <= 0 || System.currentTimeMillis() - message.createTime > RECENT_MS) return
            background {
                val about = message.xml ?: return@background
                val size = about.textAt("appmsg", "appattach", "totallen").toLongOrNull() ?: return@background
                if (about.textAt("appmsg", "type") != DOCUMENT || size > config[largestMb] * 1024L * 1024 || !config[metered] && isMetered()) return@background
                // WeChat changes a message several times while it loads its document.
                val isNew = synchronized(asked) {
                    if (asked.size > MOST) asked.remove(asked.first())
                    asked.add("${message.talker}/${message.id}")
                }
                if (isNew) Members.invoke(queries.method(MediaQueries.LoadDocument), null, null, message.message)
            }
        }
        after(MessageQueries.Insert) { args[0]?.let { consider(StoredMessage(it)) } }
        after(MessageQueries.Update) { args[1]?.let { consider(StoredMessage(it)) } }
    }
}
