package me.dartcv.nuke.feature.calls

import android.content.DialogInterface
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.CallQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Voice messages, videos, the camera and the scanner work during a call. Calls themselves are asked about in another way. */
@Feature(id = "calls.no_chat_limits", category = Category.CALLS, hotToggle = true)
@Requires(queries = [CallQueries.BusyChecks::class, CallQueries.BusyInGroupCall::class, CallQueries.CameraInGroupCall::class])
object NoChatLimits : FeatureEntry {
    override fun FeatureScope.install() {
        // Those with a listener belong to the pages that check the user's face, which cannot do without the camera.
        val checks = queries.methods(CallQueries.BusyChecks)
            .filter { it.parameterCount > 0 && DialogInterface.OnClickListener::class.java !in it.parameterTypes }
        forceResult(*checks.toTypedArray(), value = false)
        forceResult(CallQueries.BusyInGroupCall, CallQueries.CameraInGroupCall, value = false)
    }
}
