package me.dartcv.nuke.feature.media

import android.app.Activity
import android.view.View
import me.dartcv.nuke.feature.api.BoolOption
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.chat.fieldOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.SingleFieldQuery
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Loads the original of a picture or video of a chat as soon as WeChat offers it, as a tap on the button would. */
@Feature(id = "media.view_originals", category = Category.MEDIA, hotToggle = true)
@Requires(
    queries = [
        MediaQueries.OfferPicture::class, MediaQueries.PictureButton::class, MediaQueries.OfferVideo::class, MediaQueries.VideoButton::class,
        MediaQueries.ShownMessage::class,
    ],
)
object ViewOriginals : FeatureEntry {
    val pictures = boolOption(default = true)
    val videos = boolOption()

    override fun FeatureScope.install() {
        // Once for each message while a page is open: WeChat offers what it could not load again, which would go on for ever.
        val asked = WeakHashMap<Activity, MutableSet<Long>>()
        tapWhenOffered(MediaQueries.OfferPicture, MediaQueries.PictureButton, pictures, asked)
        tapWhenOffered(MediaQueries.OfferVideo, MediaQueries.VideoButton, videos, asked)
    }

    private fun FeatureScope.tapWhenOffered(offer: SingleMethodQuery, button: SingleFieldQuery, option: BoolOption, asked: MutableMap<Activity, MutableSet<Long>>) {
        val field = queries.field(button).apply { isAccessible = true }
        after(offer) {
            val page = receiver as Activity
            if (!config[option] || !isOffered(field.get(page) as View?)) return@after
            val message = shownIn(page) ?: return@after
            // WeChat is still in the middle of showing the page.
            post {
                val view = field.get(page) as View?
                if (isOffered(view) && shownIn(page) == message && asked.getOrPut(page) { mutableSetOf() }.add(message)) (page as View.OnClickListener).onClick(view)
            }
        }
    }

    private fun isOffered(button: View?) = button != null && button.visibility == View.VISIBLE && button.isEnabled

    private fun FeatureScope.shownIn(page: Activity): Long? {
        val shown = queries.method(MediaQueries.ShownMessage)
        val pages = fieldOf(page.javaClass, shown.declaringClass).get(page) ?: return null
        return Members.invoke(shown, pages)?.let(::StoredMessage)?.id
    }
}
