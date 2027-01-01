package me.dartcv.nuke.feature.other

import android.content.Context
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.common.copyText
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.DebugQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Asks WeChat's page "About WeChat" for the text that it puts into a report and copies it. It catches the text on the one
 * text view setter that the click uses and lets no other text pass while it runs.
 */
@Feature(id = "other.debug_info", category = Category.OTHER, hotToggle = true)
@Requires(queries = [DebugQueries.DebugInfoClick::class, DebugQueries.AboutHeader::class, DebugQueries.SetText::class])
object DebugInfo : FeatureEntry {
    val copy = actionOption()

    override fun FeatureScope.install() = onTap(copy) {
        val activity = ui.activity ?: return@onTap
        val clicked = runCatching { debugText(activity) }.getOrNull()
        if (clicked.isNullOrBlank()) {
            ui.toast(R.string.notice_debug_info_failed)
        } else if (activity.copyText(clicked)) {
            ui.toast(R.string.notice_debug_info_copied)
        } else {
            ui.toast(R.string.web_copy_failed)
        }
    }

    private fun FeatureScope.debugText(activity: Context): String? {
        val click = queries.method(DebugQueries.DebugInfoClick)
        val headerClass = queries.clazz(DebugQueries.AboutHeader)
        val header = headerClass.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(activity)
        val listenerClass = click.declaringClass
        val constructor = listenerClass.declaredConstructors.firstOrNull { c ->
            c.parameterCount == 1 && c.parameterTypes[0].isAssignableFrom(headerClass)
        } ?: listenerClass.declaredConstructors.firstOrNull { it.parameterCount == 1 }
        val listener = checkNotNull(constructor) { "The click listener has no constructor for its header" }
            .apply { isAccessible = true }.newInstance(header)
        // The click ignores a second tap within 300 ms; make this one look like the first.
        for (field in listenerClass.declaredFields) {
            if (field.type == Long::class.javaPrimitiveType) {
                field.isAccessible = true
                field.setLong(listener, System.currentTimeMillis())
            }
        }
        val captured = arrayOfNulls<String>(1)
        val hook = hooks.before(queries.method(DebugQueries.SetText)) {
            val text = args[0] as? CharSequence
            if (!text.isNullOrBlank()) captured[0] = text.toString()
            returnEarly(null)
        }
        try {
            Members.invoke(click, listener, View(activity))
        } finally {
            hook.unsubscribe()
        }
        return captured[0]
    }
}
