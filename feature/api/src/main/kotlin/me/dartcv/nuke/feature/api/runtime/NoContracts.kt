package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason

/** For a process that runs no capabilities: every one of them is locked. */
object NoContracts : ContractAccess {
    override fun state(id: String) = ContractState(listOf(LockReason(LockKind.CAPABILITY, id, "No capabilities in this process")), false)

    override fun idOf(contract: Any): String? = null

    override fun clientFor(featureId: String, declared: Set<String>): CapabilityClient = object : CapabilityClient {
        override fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions): Call<R> = missing()
        override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription = missing()
        private fun missing(): Nothing = error("No capabilities in this process")
    }
}
