package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg

/** What is cut for an avatar stays transparent: WeChat writes it as a JPEG, which cannot be, and uploads a picture of that size as it is. */
@Feature(id = "contacts.transparent_avatar", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [AvatarQueries.Save::class, AvatarQueries.CropPage::class])
object TransparentAvatar : FeatureEntry {
    /** What the page is opened with for an avatar. */
    private const val AVATAR = 1

    /** False for what came from a JPEG, which stays one. Replaced in tests. */
    internal var mayBeTransparent: (Bitmap) -> Boolean = Bitmap::hasAlpha

    private class Page(@Volatile var isOpen: Boolean = false)

    override fun FeatureScope.install() {
        val crop = queries.clazz(AvatarQueries.CropPage)
        val page = Page()
        ui.onActivity { activity, isFront ->
            if (crop.isInstance(activity)) page.isOpen = isFront && activity.intent.getIntExtra("CropImageMode", 0) == AVATAR
        }
        // On a thread of its own.
        before(AvatarQueries.Save) {
            if (page.isOpen && args[2] == CompressFormat.JPEG && mayBeTransparent(arg(0))) args[2] = CompressFormat.PNG
        }
    }
}
