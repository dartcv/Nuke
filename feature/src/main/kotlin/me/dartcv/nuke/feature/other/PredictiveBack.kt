package me.dartcv.nuke.feature.other

import me.dartcv.nuke.runtime.hook.opt
import java.lang.reflect.Field
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.SystemExtraQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Lets Android play its predictive back animation for WeChat's pages. WeChat's manifest turns the callback off; flipping the
 * hidden flag lets the system ask the Activity before the gesture ends. Pages with their own back handling keep working,
 * though a page whose back key does something unusual may not save its state.
 */
@Feature(id = "other.predictive_back", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemExtraQueries.ActivityInfoCopy::class, SystemExtraQueries.ApplicationInfoCopy::class])
@Optional(queries = [SystemExtraQueries.LaunchActivity::class])
object PredictiveBack : FeatureEntry {
    private const val ENABLE = 1 shl 2
    private const val DISABLE = 1 shl 3
    private const val EXT_ENABLE = 1 shl 3

    override fun FeatureScope.install() {
        after(SystemExtraQueries.ActivityInfoCopy) {
            val info = receiver ?: args.opt(0) ?: return@after
            enableActivityInfo(info)
        }
        after(SystemExtraQueries.ApplicationInfoCopy) {
            val info = receiver ?: args.opt(0) ?: return@after
            enableApplicationInfo(info)
        }
        if (isAvailable(SystemExtraQueries.LaunchActivity)) {
            before(SystemExtraQueries.LaunchActivity) {
                val record = args.opt(0) ?: return@before
                val info = Members.fieldOrNull(record, "activityInfo") ?: return@before
                enableActivityInfo(info)
            }
        }
    }

    private fun enableActivityInfo(info: Any) {
        val field = fieldOf(info.javaClass, "privateFlags") ?: return
        runCatching { field.setInt(info, enabledActivityFlags(field.getInt(info))) }
    }

    private fun enableApplicationInfo(info: Any) {
        val field = fieldOf(info.javaClass, "privateFlagsExt") ?: return
        runCatching { field.setInt(info, field.getInt(info) or EXT_ENABLE) }
    }

    private fun fieldOf(type: Class<*>, name: String): Field? {
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            current.declaredFields.firstOrNull { it.name == name }?.let { return it.apply { isAccessible = true } }
            current = current.superclass
        }
        return null
    }
}

/** Turns on the flag that opts ahead-of-time back dispatch in, and off the one that forbids it. */
internal fun enabledActivityFlags(flags: Int): Int = (flags or (1 shl 2)) and (1 shl 3).inv()
