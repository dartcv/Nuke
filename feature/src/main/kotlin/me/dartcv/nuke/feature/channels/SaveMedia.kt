package me.dartcv.nuke.feature.channels

import android.content.Context
import android.view.Menu
import android.view.MenuItem
import java.lang.ref.WeakReference
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.filledIcon
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChannelsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg

/**
 * Saves the videos and pictures of Channels to the album from the menu of each. WeChat does it itself, as it does for one's own
 * posts: the files are encrypted, and it has the keys.
 */
@Feature(id = "channels.save_media", category = Category.CHANNELS, hotToggle = true)
@Requires(
    queries = [
        ChannelsQueries.Save::class, ChannelsQueries.FillMenu::class, ChannelsQueries.MenuTaps::class, ChannelsQueries.LikedMenuTap::class,
    ],
)
object SaveMedia : FeatureEntry {
    // As WeChat numbers the kinds of posts, and the entries for them in the menu of one's own.
    private const val PICTURES = 2
    private const val VIDEO = 4
    private const val SAVE_VIDEO = 240
    private const val SAVE_PICTURES = 241

    private class Shown(val item: WeakReference<MenuItem>, val save: () -> Unit)

    override fun FeatureScope.install() {
        val save = queries.method(ChannelsQueries.Save)
        var shown: Shown? = null
        after(ChannelsQueries.FillMenu) {
            shown = null
            if (outcome !is Outcome.Returned) return@after
            val context = arg<Context>(0)
            val post = args[1]!!
            val menu = arg<Menu>(2)
            val kind = Members.call(Members.call(post, "getFeedObject")!!, "getMediaType")
            val id = if (kind == VIDEO) SAVE_VIDEO else if (kind == PICTURES) SAVE_PICTURES else return@after
            if (menu.findItem(id) != null) return@after
            val item = menu.add(0, id, 0, Strings.get(R.string.menu_save_to_album))
            context.filledIcon("download").let { if (it != 0) item.setIcon(it) }
            val helper = receiver
            shown = Shown(WeakReference(item)) { Members.invoke(save, helper, context, post, kind == VIDEO) }
        }
        before(*queries.methods(ChannelsQueries.MenuTaps).toTypedArray(), queries.method(ChannelsQueries.LikedMenuTap)) {
            val tapped = shown ?: return@before
            if (tapped.item.get() !== (0 until args.size).firstNotNullOfOrNull { args[it] as? MenuItem }) return@before
            shown = null
            returnEarly(null)
            post { tapped.save() }
        }
    }
}
