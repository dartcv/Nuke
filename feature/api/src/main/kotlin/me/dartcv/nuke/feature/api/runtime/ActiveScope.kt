package me.dartcv.nuke.feature.api.runtime

import android.app.Activity
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.feature.api.ActionOption
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureConfig
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEvents
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.FeatureUi
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.Pending
import me.dartcv.nuke.host.ui.Screen
import me.dartcv.nuke.runtime.hook.AfterFrame
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.CallFrame
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.QuerySnapshot
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.InterceptFrame
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.Subscription
import java.io.File
import java.lang.reflect.Executable
import java.util.concurrent.atomic.AtomicReference

/** Everything one installed feature registered; [close] releases it, newest first, exactly once. */
internal class ActiveScope(
    private val feature: FeatureDescriptor,
    private val contracts: ContractAccess,
    backend: HookService,
    /** The results the feature was started with. */
    val basis: QuerySnapshot,
    override val queries: QueryResults,
    private val surroundings: Surroundings,
    private val read: (Option<*>) -> Any?,
    private val write: (Option<*>, Any?) -> Unit,
    /** A callback failed that no Hook called; the feature goes on (docs/11 section 3, EVENT_DELIVERY). */
    private val onCallbackFailure: (Throwable) -> Unit,
    private val onCloseFailure: (Throwable) -> Unit,
) : FeatureScope {
    private val lock = Any()
    private val closeActions = mutableListOf<() -> Unit>()
    private val changeActions = mutableListOf<() -> Unit>()
    private val taps = HashMap<ActionOption, () -> Unit>()
    private var closed = false

    override val isClosed: Boolean get() = synchronized(lock) { closed }

    override val hooks: HookService = ScopedHooks(backend)

    private val declared = (feature.requiredContracts + feature.optionalContracts).toSet()

    /** The optional contracts that could be used when the feature started. */
    val basisContracts: Set<String> = feature.optionalContracts.filterTo(HashSet()) { contracts.state(it).isAvailable }

    override val caps: CapabilityClient = ScopedClient(contracts.clientFor(feature.id, declared))

    override val events: FeatureEvents = object : FeatureEvents {
        override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription = caps.subscribe(event, listener)
    }

    override fun isAvailable(capability: Capability<*, *>): Boolean = isContractAvailable(capability)

    override fun isAvailable(event: Event<*>): Boolean = isContractAvailable(event)

    override val config: FeatureConfig = object : FeatureConfig {
        @Suppress("UNCHECKED_CAST") // read returns the option's own value type.
        override fun <T> get(option: Option<T>): T = read(option) as T

        override fun <T> set(option: Option<T>, value: T) = write(option, value)

        override fun onChange(action: () -> Unit) = register(changeActions, action)
    }

    override fun onClose(action: () -> Unit) = register(closeActions, action)

    override val folder: File get() = surroundings.folder(feature.id)

    override val ui: FeatureUi = ScopedUi(surroundings.screen)

    override fun onTap(option: ActionOption, action: () -> Unit) {
        read(option) // Refuses one of another feature.
        synchronized(lock) { taps[option] = action }
    }

    /** What fails in it is recorded as in any callback, and thrown for the one who tapped. */
    fun tap(option: ActionOption) {
        val action = checkNotNull(synchronized(lock) { taps[option] }) { "${feature.id} does nothing for this option" }
        try {
            whileOpen(action)
        } catch (t: Throwable) {
            if (t !is VirtualMachineError) onCallbackFailure(t)
            throw t
        }
    }

    override fun post(delayMs: Long, action: () -> Unit): Pending {
        // The task may run, and the scope may close, before this thread knows how to cancel it.
        val cancel = AtomicReference<() -> Unit>()
        val forget: () -> Unit = { cancel.get()?.invoke() }
        synchronized(lock) {
            if (closed) return Pending {}
            closeActions += forget
        }
        cancel.set(
            surroundings.screen.post(delayMs) {
                synchronized(lock) { closeActions -= forget }
                contained(action)
            },
        )
        if (isClosed) forget()
        return Pending {
            synchronized(lock) { closeActions -= forget }
            forget()
        }
    }

    override fun background(action: () -> Unit) = surroundings.background { contained(action) }

    /** Runs a callback that WeChat's own code would otherwise have to survive. */
    private fun contained(action: () -> Unit) {
        try {
            whileOpen(action)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onCallbackFailure(t)
        }
    }

    private inner class ScopedUi(private val screen: Screen) : FeatureUi {
        override val activity: Activity? get() = screen.activity

        override fun toast(text: String) {
            if (!isClosed) screen.toast(text)
        }

        override fun openSettings() {
            activity?.let(surroundings::openSettings)
        }

        override fun dialog(create: () -> DialogContent): OpenDialog? {
            val activity = activity ?: return null
            var dialog: OpenDialog? = null
            val close: () -> Unit = { screen.post(0) { dialog?.close() } }
            onClose(close)
            return surroundings.dialog(activity, create(), ::contained) { synchronized(lock) { closeActions -= close } }.also { dialog = it }
        }

        override fun onActivity(change: (Activity, Boolean) -> Unit) {
            val stop = screen.listen { activity, front -> contained { change(activity, front) } }
            onClose(stop)
        }
    }

    /** A failing subscription is dropped; the others go on (docs/11 section 3, EVENT_DELIVERY). */
    fun configChanged(onFailure: (Throwable) -> Unit) {
        for (action in synchronized(lock) { changeActions.toList() }) {
            if (isClosed) return
            try {
                action()
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                synchronized(lock) { changeActions -= action }
                onFailure(t)
            }
        }
    }

    fun close() {
        val actions = synchronized(lock) {
            if (closed) return
            closed = true
            closeActions.asReversed().toList()
        }
        for (action in actions) {
            try {
                action()
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                onCloseFailure(t)
            }
        }
    }

    private fun register(list: MutableList<() -> Unit>, action: () -> Unit) = synchronized(lock) {
        check(!closed) { "Feature scope is closed" }
        list += action
    }

    private fun isContractAvailable(contract: Any): Boolean {
        val id = contracts.idOf(contract)
        require(id in declared) { "${feature.id} does not declare ${id ?: contract.javaClass.name}" }
        return contracts.state(id!!).isAvailable
    }

    /** Using the scope fails once another thread closed it; for a callback under way that is no failure of the feature. */
    private fun whileOpen(action: () -> Unit) {
        if (isClosed) return
        try {
            action()
        } catch (e: IllegalStateException) {
            if (!isClosed) throw e
        }
    }

    private inner class ScopedClient(private val backend: CapabilityClient) : CapabilityClient {
        override fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions): Call<R> {
            check(!isClosed) { "Feature scope is closed" }
            val call = backend.newCall(capability, request, options)
            return object : Call<R> by call {
                override fun enqueue(callback: (CapResult<R>) -> Unit) = call.enqueue { whileOpen { callback(it) } }
            }
        }

        override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription {
            check(!isClosed) { "Feature scope is closed" }
            val subscription = backend.subscribe(event) { whileOpen { listener(it) } }
            val cancel = { subscription.cancel() }
            try {
                onClose(cancel)
            } catch (e: IllegalStateException) {
                // Closed by another thread in the meantime.
                subscription.cancel()
                throw e
            }
            return EventSubscription {
                synchronized(lock) { closeActions -= cancel }
                subscription.cancel()
            }
        }
    }

    private inner class ScopedHooks(private val backend: HookService) : HookService {
        override fun before(target: Executable, priority: Int, callback: BeforeFrame.() -> Unit): Subscription =
            own { backend.before(target, priority, callback) }

        override fun after(target: Executable, priority: Int, callback: AfterFrame.() -> Unit): Subscription =
            own { backend.after(target, priority, callback) }

        override fun replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription =
            own { backend.replace(target, callback) }

        override fun intercept(target: Executable, callback: InterceptFrame.() -> Outcome): Subscription =
            own { backend.intercept(target, callback) }

        override fun supports(capability: HookCapability): Boolean = backend.supports(capability)

        private fun own(subscribe: () -> Subscription): Subscription {
            check(!isClosed) { "Feature scope is closed" }
            val subscription = subscribe()
            try {
                onClose(subscription::unsubscribe)
            } catch (e: IllegalStateException) {
                // Closed by another thread in the meantime.
                subscription.unsubscribe()
                throw e
            }
            return subscription
        }
    }
}
