package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.hook.HookPhase

/** Maps a dispatcher HookFailure onto a failure record's subject and phase. */
internal object HookFailures {
    private const val SYSTEM_PREFIX = "system."

    fun ownerType(owner: String): OwnerType = if (owner.startsWith(SYSTEM_PREFIX)) OwnerType.SYSTEM else OwnerType.FEATURE

    fun phase(phase: HookPhase): FailurePhase = when (phase) {
        HookPhase.BEFORE -> FailurePhase.BEFORE_CALLBACK
        HookPhase.AFTER -> FailurePhase.AFTER_CALLBACK
        HookPhase.REPLACE -> FailurePhase.REPLACE_CALLBACK
        HookPhase.INTERCEPT -> FailurePhase.INTERCEPT_CALLBACK
    }
}
