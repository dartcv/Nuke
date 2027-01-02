package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.view.View
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.SingleMethodQuery
import java.lang.reflect.Field
import java.util.WeakHashMap

/** The radius of the corners as a part of the side, in the drawable that [draw] belongs to: one of WeChat's two for avatars. */
internal fun FeatureScope.cornerField(draw: SingleMethodQuery): Field = queries.method(draw).declaringClass.instanceFields { it == Float::class.javaPrimitiveType }.single()

/**
 * Main thread. Has each page of WeChat draw all of its views again: when the user first sees it from now on, when the feature
 * ends, and when what this gives is called.
 */
internal fun FeatureScope.drawAgain(): () -> Unit {
    val seen = WeakHashMap<Activity, Unit>()
    fun draw(page: Activity) = page.window?.decorView?.tree()?.forEach(View::invalidate)
    fun see(page: Activity) {
        if (seen.put(page, Unit) == null) draw(page)
    }
    ui.activity?.let(::see)
    ui.onActivity { page, isFront -> if (isFront) see(page) }
    val drawAll = { seen.keys.forEach(::draw) }
    onCloseUi(drawAll)
    return drawAll
}
