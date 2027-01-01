package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.runtime.diagnostics.LockReason

/** What the manager needs to know about capabilities and events; the application module connects their runtime. */
interface ContractAccess {
    fun state(id: String): ContractState

    /** The id of a Capability or Event object. */
    fun idOf(contract: Any): String?

    fun clientFor(featureId: String, declared: Set<String>): CapabilityClient
}

/** [reasons] lead from the contract itself to the root of the problem; empty when it can be used. */
class ContractState(val reasons: List<LockReason>, /** Only a scan is missing. */ val isPending: Boolean) {
    val isAvailable: Boolean get() = reasons.isEmpty()

    companion object {
        val AVAILABLE = ContractState(emptyList(), false)
    }
}
