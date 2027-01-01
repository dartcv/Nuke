package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.annotation.Stage
import java.lang.reflect.Modifier

/** WeChat runs on when the phone has little space left, instead of covering itself with a warning and stopping its messages. */
@Feature(id = "other.no_storage_warning", category = Category.OTHER, stage = Stage.CRITICAL)
@Requires(queries = [SystemQueries.FreeBytes::class, SystemQueries.StorageState::class])
object NoStorageWarning : FeatureEntry {
    /** More than any threshold. */
    private const val PLENTY = 1L shl 40

    override fun FeatureScope.install() {
        forceResult(SystemQueries.FreeBytes, value = PLENTY)
        // WeChat looked for the first time before there were Hooks, and acts on it when its first page opens.
        for (flag in queries.clazz(SystemQueries.StorageState).declaredFields) {
            if (flag.type != Boolean::class.javaPrimitiveType || !Modifier.isStatic(flag.modifiers) || Modifier.isFinal(flag.modifiers)) continue
            flag.isAccessible = true
            flag.setBoolean(null, false)
        }
    }
}
