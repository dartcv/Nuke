package me.dartcv.nuke.feature.other

import android.view.Window
import android.view.WindowManager.LayoutParams
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg

/** Pages with a code leave the brightness as it is. */
@Feature(id = "other.no_high_brightness", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.PaymentBrightness::class])
object NoHighBrightness : FeatureEntry {
    /**
     * What these pages set, each in code of its own. Videos and mini programs set what the user or their author wants, the
     * scan of a face more, for its light.
     */
    private val OF_CODES = setOf(0.8f, 0.85f)

    override fun FeatureScope.install() {
        before(Window::class.java.getMethod("setAttributes", LayoutParams::class.java)) {
            val attributes = args[0] as? LayoutParams ?: return@before
            if (attributes.screenBrightness in OF_CODES) attributes.screenBrightness = LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        before(SystemQueries.PaymentBrightness) {
            if (arg<Float>(0) > 0) args[0] = LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }
}
