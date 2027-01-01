package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecorder
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.log.Log

/** The result of [action], or [fallback] after recording its failure: one broken file must not stop the rest of startup. */
internal fun <T> FailureRecorder.contained(owner: String, fallback: T, action: () -> T): T = try {
    action()
} catch (e: Exception) {
    record(OwnerType.SYSTEM, owner, FailurePhase.STARTUP, e)
    Log.e("startup_step_failed owner=$owner", e)
    fallback
}
