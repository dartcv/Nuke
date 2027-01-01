package me.dartcv.nuke.feature.look

import android.animation.ValueAnimator
import android.view.View
import android.widget.ImageView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.Carousel
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.hook.arg

/** Turns every picture and icon that the user can see. */
@Feature(id = "look.rotate_images", category = Category.LOOK, hotToggle = true)
object RotateImages : FeatureEntry {
    /** How long one turn takes. */
    val turnMs = intOption(default = 3000, range = 200..60_000)

    override fun FeatureScope.install() = installWith(ValueAnimator(), ui.activity?.window?.decorView)

    /** For tests, which have neither animations nor windows. [screen] is what the user sees already. */
    internal fun FeatureScope.installWith(animator: ValueAnimator, screen: View?) {
        val carousel = Carousel(animator)
        // Android calls it when an image appears on the screen or leaves it, for whatever reason.
        after(ImageView::class.java.getMethod("onVisibilityAggregated", Boolean::class.javaPrimitiveType)) {
            val image = receiver as ImageView
            if (arg<Boolean>(0)) carousel.add(image) else carousel.remove(image)
        }
        onClose(carousel::clear)
        carousel.setTurn(config[turnMs])
        config.onChange { carousel.setTurn(config[turnMs]) }
        screen?.tree()?.filter { it is ImageView && it.isShown }?.forEach(carousel::add)
    }
}
