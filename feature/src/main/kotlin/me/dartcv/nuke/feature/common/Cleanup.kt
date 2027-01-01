package me.dartcv.nuke.feature.common

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.runtime.log.Log
import java.util.Collections
import java.util.WeakHashMap

/**
 * Runs [action] on the main thread when the scope closes. It closes there when the user turns the feature off, and anywhere when
 * the feature failed.
 */
internal fun FeatureScope.onCloseUi(action: () -> Unit) = onClose {
    if (Looper.myLooper() == Looper.getMainLooper()) return@onClose action()
    Handler(Looper.getMainLooper()).post {
        try {
            action()
        } catch (e: RuntimeException) {
            Log.w("cleanup_failed", e)
        }
    }
}

/** Main thread. Views that a feature puts among WeChat's own; they go with it. */
internal class AddedViews(scope: FeatureScope) {
    private val all = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    init {
        scope.onCloseUi { for (view in all) (view.parent as? ViewGroup)?.removeView(view) }
    }

    /** At the end when [index] is negative. */
    fun add(view: View, to: ViewGroup, index: Int = -1) {
        to.addView(view, index)
        all += view
    }
}
