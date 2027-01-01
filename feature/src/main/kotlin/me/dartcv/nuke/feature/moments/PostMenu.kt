package me.dartcv.nuke.feature.moments

import android.view.Menu
import android.view.MenuItem
import android.view.View
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.filledIcon
import me.dartcv.nuke.feature.common.ownerOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg
import java.lang.ref.WeakReference

// The menu that a long press on a part of a post in the timeline opens: on its text, a picture, its video or its link. A feature
// that uses it names OfRow, PostOfTouch, Menu, PicturesMenu, MenuTaps and PicturesMenuTap of MomentsQueries in @Requires.

/**
 * Adds an item to the menu of the posts that [fits] accepts. [title] is a string of the module and tells the item from those of
 * WeChat and of other features. [icon] is the name of one of WeChat's drawables without its beginning "icons_filled_". [onTap]
 * runs on the main thread after the menu has gone; it must not keep the post.
 */
internal fun FeatureScope.addToPostMenu(title: Int, icon: String, fits: (StoredPost) -> Boolean = { true }, onTap: (StoredPost) -> Unit) {
    val postOfTouch = queries.method(MomentsQueries.PostOfTouch)
    val ofRow = queries.method(MomentsQueries.OfRow)
    // WeChat need not tell when a menu goes without a tap, so nothing here may hold it.
    var shown: Pair<WeakReference<MenuItem>, StoredPost>? = null
    after(MomentsQueries.Menu, MomentsQueries.PicturesMenu) {
        shown = null
        if (outcome !is Outcome.Returned) return@after
        val touch = ownerOf(checkNotNull(receiver), postOfTouch.declaringClass)
        val post = StoredPost(Members.invoke(ofRow, Members.invoke(postOfTouch, touch)) ?: return@after)
        if (!fits(post)) return@after
        val item = arg<Menu>(0).add(0, title, 0, Strings.get(title))
        (arg<View>(1).context?.filledIcon(icon) ?: 0).let { if (it != 0) item.setIcon(it) }
        shown = WeakReference(item) to post
    }
    val taps = queries.methods(MomentsQueries.MenuTaps) + queries.method(MomentsQueries.PicturesMenuTap)
    before(*taps.toTypedArray()) {
        val (item, pressed) = shown ?: return@before
        if (item.get() !== arg<MenuItem>(0)) return@before
        shown = null
        returnEarly(null)
        post { onTap(pressed) }
    }
}
