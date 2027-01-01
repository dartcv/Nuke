package me.dartcv.nuke.feature.look

import android.annotation.TargetApi
import android.app.Dialog
import android.os.Build
import android.view.WindowManager.LayoutParams
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature

/** Blurs what lies behind a dialog. Android does it, and leaves it out by itself where the phone cannot or to save power. */
@Feature(id = "look.dialog_blur", category = Category.LOOK, hotToggle = true)
@TargetApi(Build.VERSION_CODES.S)
object DialogBlur : FeatureEntry {
    /** In dp. */
    val radius = intOption(default = 16, range = 2..60)

    override fun FeatureScope.install() {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { "Android can blur behind windows since version 12" }
        // After it, as a dialog may set its window up while it is shown.
        after(Dialog::class.java.getMethod("show")) {
            val window = (receiver as Dialog).window ?: return@after
            // Without the dim it is a hint or a page of its own, not a dialog.
            if (window.attributes.flags and LayoutParams.FLAG_DIM_BEHIND == 0) return@after
            window.addFlags(LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = (config[radius] * window.context.resources.displayMetrics.density).toInt() }
        }
    }
}
