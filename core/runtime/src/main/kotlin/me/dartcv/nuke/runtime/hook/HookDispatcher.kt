package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Turns one backend attachment per target into many business subscriptions (docs/04 section 5).
 *
 * Subscriptions are stored as immutable snapshots: a call reads the snapshot once when it starts, so
 * subscribing or unsubscribing during a call takes effect from the next call on.
 */
class HookDispatcher(private val backend: HookBackend, private val failures: HookFailureSink) {
    private val lock = Any()
    private val targets = HashMap<Executable, TargetHooks>()
    private var sequence = 0L

    fun serviceFor(owner: String): HookService {
        require(owner.isNotBlank()) { "Hook owner must not be blank" }
        return Service(owner)
    }

    private inner class Service(private val owner: String) : HookService {
        override fun before(target: Executable, priority: Int, callback: BeforeFrame.() -> Unit): Subscription {
            requireNotConstructor(target, "before")
            return subscribe(target, Entry(owner, HookPhase.BEFORE, priority, callback))
        }

        override fun after(target: Executable, priority: Int, callback: AfterFrame.() -> Unit): Subscription =
            subscribe(target, Entry(owner, HookPhase.AFTER, priority, callback))

        override fun replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription {
            requireNotConstructor(target, "replace")
            return subscribe(target, Entry(owner, HookPhase.REPLACE, HookService.DEFAULT_PRIORITY, callback))
        }

        override fun intercept(target: Executable, callback: InterceptFrame.() -> Outcome): Subscription {
            requireNotConstructor(target, "intercept")
            if (!backend.supports(HookCapability.INTERCEPT)) {
                throw UnsupportedOperationException("Hook backend '${backend.id}' does not support intercept")
            }
            return subscribe(target, Entry(owner, HookPhase.INTERCEPT, HookService.DEFAULT_PRIORITY, callback))
        }

        override fun supports(capability: HookCapability): Boolean = backend.supports(capability)
    }

    private fun requireNotConstructor(target: Executable, what: String) {
        require(target !is Constructor<*>) { "Constructors support only after hooks, not $what: $target" }
    }

    private fun subscribe(target: Executable, entry: Entry): Subscription = synchronized(lock) {
        entry.sequence = sequence++
        val existing = targets[target]
        val hooks = existing ?: TargetHooks(target)
        if (entry.phase == HookPhase.REPLACE) {
            hooks.snapshot.replace?.let { check(false) { "Target $target already has a replace hook from '${it.owner}'" } }
        }
        hooks.snapshot = hooks.snapshot.plus(entry)
        if (existing == null) {
            // A failed attach leaves nothing registered; the next subscription attaches again.
            backend.attach(target, hooks)
            targets[target] = hooks
        }
        EntrySubscription(hooks, entry)
    }

    private inner class EntrySubscription(private val hooks: TargetHooks, private val entry: Entry) : Subscription {
        private val removed = AtomicBoolean(false)
        override val owner: String get() = entry.owner

        override fun unsubscribe() {
            if (!removed.compareAndSet(false, true)) return
            synchronized(lock) { hooks.snapshot = hooks.snapshot.minus(entry) }
        }
    }

    private class Entry(val owner: String, val phase: HookPhase, val priority: Int, val callback: Any) {
        var sequence = 0L
    }

    private class Snapshot(
        /** Before and after subscriptions, highest priority first, then in subscription order. */
        val ordered: List<Entry>,
        val replace: Entry?,
        val intercepts: List<Entry>,
    ) {
        fun plus(entry: Entry): Snapshot = when (entry.phase) {
            HookPhase.BEFORE, HookPhase.AFTER -> Snapshot(
                (ordered + entry).sortedWith(compareByDescending<Entry> { it.priority }.thenBy { it.sequence }),
                replace,
                intercepts,
            )
            HookPhase.REPLACE -> Snapshot(ordered, entry, intercepts)
            HookPhase.INTERCEPT -> Snapshot(ordered, replace, intercepts + entry)
        }

        fun minus(entry: Entry): Snapshot = Snapshot(
            ordered.filter { it !== entry },
            replace.takeUnless { it === entry },
            intercepts.filter { it !== entry },
        )

        companion object {
            val EMPTY = Snapshot(emptyList(), null, emptyList())
        }
    }

    /** Mutable state of one call, shared by the frames handed to its callbacks. */
    private class CallState(val target: Executable, val receiver: Any?, var args: Array<Any?>) {
        var outcome: Outcome? = null
    }

    private class Invocation(val snapshot: Snapshot) : InvocationToken {
        val entered = ArrayList<Entry>()
    }

    private inner class TargetHooks(private val target: Executable) : BackendCallbacks {
        @Volatile
        var snapshot: Snapshot = Snapshot.EMPTY

        override fun enter(frame: BackendFrame): InvocationToken {
            val invocation = Invocation(snapshot)
            val state = CallState(target, frame.receiver, frame.arguments.copyOf())
            runBefores(invocation, state)
            if (state.outcome == null) runReplace(invocation.snapshot, state)
            frame.arguments = state.args.copyOf()
            frame.outcome = state.outcome
            return invocation
        }

        override fun exit(frame: BackendFrame, token: InvocationToken) {
            val invocation = token as Invocation
            val state = CallState(target, frame.receiver, frame.arguments.copyOf())
            state.outcome = frame.outcome ?: Outcome.Returned(null)
            runAfters(invocation, state)
            frame.outcome = state.outcome
        }

        override fun around(frame: BackendFrame, proceed: (Array<Any?>) -> Outcome): Outcome {
            val invocation = Invocation(snapshot)
            val state = CallState(target, frame.receiver, frame.arguments.copyOf())
            runBefores(invocation, state)
            if (state.outcome == null) {
                // After hooks see the arguments as the before stage left them.
                val submitted = state.args.copyOf()
                state.outcome = runChain(invocation.snapshot, state, 0, proceed)
                state.args = submitted
            }
            runAfters(invocation, state)
            return state.outcome!!
        }
    }

    private fun runBefores(invocation: Invocation, state: CallState) {
        for (entry in invocation.snapshot.ordered) {
            if (entry.phase == HookPhase.AFTER) {
                invocation.entered += entry
                continue
            }
            val savedArgs = state.args.copyOf()
            val savedOutcome = state.outcome
            val guard = FrameGuard()
            try {
                @Suppress("UNCHECKED_CAST")
                (entry.callback as (BeforeFrame) -> Unit)(BeforeFrameImpl(state, guard))
            } catch (t: Throwable) {
                state.args = savedArgs
                state.outcome = savedOutcome
                fail(entry, state.target, t)
            } finally {
                guard.invalidate()
            }
            if (state.outcome != null) return
        }
    }

    private fun runReplace(snapshot: Snapshot, state: CallState) {
        val entry = snapshot.replace ?: return
        val guard = FrameGuard()
        try {
            @Suppress("UNCHECKED_CAST")
            val outcome = (entry.callback as (CallFrame) -> Outcome)(ReadOnlyFrame(state, guard))
            validate(state.target, outcome)
            state.outcome = outcome
        } catch (t: Throwable) {
            fail(entry, state.target, t)
        } finally {
            guard.invalidate()
        }
    }

    /** Intercepts nest outermost first; the innermost link is the replace hook or the original. */
    private fun runChain(snapshot: Snapshot, state: CallState, index: Int, proceed: (Array<Any?>) -> Outcome): Outcome {
        if (index == snapshot.intercepts.size) {
            state.outcome = null
            runReplace(snapshot, state)
            return state.outcome ?: proceed(state.args.copyOf())
        }
        val entry = snapshot.intercepts[index]
        val savedArgs = state.args.copyOf()
        val guard = FrameGuard()
        val frame = InterceptFrameImpl(state, guard) { runChain(snapshot, state, index + 1, proceed) }
        return try {
            @Suppress("UNCHECKED_CAST")
            val outcome = (entry.callback as (InterceptFrame) -> Outcome)(frame)
            validate(state.target, outcome)
            outcome
        } catch (t: Throwable) {
            fail(entry, state.target, t)
            frame.proceeded ?: run {
                state.args = savedArgs
                runChain(snapshot, state, index + 1, proceed)
            }
        } finally {
            guard.invalidate()
        }
    }

    private fun runAfters(invocation: Invocation, state: CallState) {
        if (state.target is Constructor<*> && state.outcome is Outcome.Thrown) return
        for (entry in invocation.entered.asReversed()) {
            val savedOutcome = state.outcome
            val guard = FrameGuard()
            try {
                @Suppress("UNCHECKED_CAST")
                (entry.callback as (AfterFrame) -> Unit)(AfterFrameImpl(state, guard))
            } catch (t: Throwable) {
                state.outcome = savedOutcome
                fail(entry, state.target, t)
            } finally {
                guard.invalidate()
            }
        }
    }

    private fun validate(target: Executable, outcome: Outcome) {
        if (outcome is Outcome.Returned) CallValidation.returned(target, outcome.value)
    }

    private fun fail(entry: Entry, target: Executable, error: Throwable) {
        rethrowIfFatal(error)
        try {
            failures.report(HookFailure(entry.owner, target, entry.phase, error))
        } catch (t: Throwable) {
            rethrowIfFatal(t)
        }
    }

    @Suppress("DEPRECATION")
    private fun rethrowIfFatal(error: Throwable) {
        if (error is VirtualMachineError || error is ThreadDeath) throw error
    }

    private open class ReadOnlyFrame(
        protected val state: CallState,
        protected val guard: FrameGuard,
        writable: Boolean = false,
    ) : CallFrame {
        private val arguments = Arguments(state.target, state.args, guard, writable)

        override val target: Executable
            get() {
                guard.check()
                return state.target
            }
        override val receiver: Any?
            get() {
                guard.check()
                return state.receiver
            }
        override val args: Arguments
            get() {
                guard.check()
                return arguments
            }
    }

    private class BeforeFrameImpl(state: CallState, guard: FrameGuard) : ReadOnlyFrame(state, guard, writable = true), BeforeFrame {
        override fun returnEarly(value: Any?) {
            guard.check()
            CallValidation.returned(state.target, value)
            state.outcome = Outcome.Returned(value)
        }

        override fun throwEarly(error: Throwable) {
            guard.check()
            state.outcome = Outcome.Thrown(error)
        }
    }

    private class InterceptFrameImpl(
        state: CallState,
        guard: FrameGuard,
        private val next: () -> Outcome,
    ) : ReadOnlyFrame(state, guard, writable = true), InterceptFrame {
        /** Result of the one allowed proceed, or null if it has not been called. */
        var proceeded: Outcome? = null
            private set

        override fun proceed(): Outcome {
            guard.check()
            check(proceeded == null) { "proceed() may be called at most once per frame" }
            return next().also { proceeded = it }
        }
    }

    private class AfterFrameImpl(state: CallState, guard: FrameGuard) : ReadOnlyFrame(state, guard), AfterFrame {
        override var outcome: Outcome
            get() {
                guard.check()
                return state.outcome!!
            }
            set(value) {
                guard.check()
                if (value is Outcome.Returned) CallValidation.returned(state.target, value.value)
                state.outcome = value
            }
    }
}
