package me.dartcv.nuke.runtime.startup

/**
 * Startup moments of docs/01 section 5: ATTACH after Application.attachBaseContext, CRITICAL before Application.onCreate,
 * EARLY after onCreate returns, DEFERRED after the first frame.
 */
enum class StartupPhase { ATTACH, CRITICAL, EARLY, DEFERRED }

/**
 * Runs listeners phase by phase. Phases only move forward; a listener registered for a phase already reached runs at
 * once. A failing listener goes to [onFailure] and never stops the others.
 */
class StartupTimeline(private val onFailure: (phase: StartupPhase, owner: String, error: Throwable) -> Unit) {
    private class Listener(val owner: String, val action: () -> Unit)

    private val lock = Any()
    private val listeners = StartupPhase.entries.associateWith { mutableListOf<Listener>() }

    @Volatile
    var reached: StartupPhase? = null
        private set

    fun on(phase: StartupPhase, owner: String, action: () -> Unit) {
        val runNow = synchronized(lock) {
            val current = reached
            if (current != null && current >= phase) {
                true
            } else {
                listeners.getValue(phase) += Listener(owner, action)
                false
            }
        }
        if (runNow) run(phase, Listener(owner, action))
    }

    fun advance(phase: StartupPhase) {
        while (true) {
            val (next, batch) = synchronized(lock) {
                val nextOrdinal = (reached?.ordinal ?: -1) + 1
                if (nextOrdinal > phase.ordinal) return
                val next = StartupPhase.entries[nextOrdinal]
                reached = next
                next to listeners.getValue(next).toList().also { listeners.getValue(next).clear() }
            }
            batch.forEach { run(next, it) }
        }
    }

    private fun run(phase: StartupPhase, listener: Listener) {
        try {
            listener.action()
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            try {
                onFailure(phase, listener.owner, t)
            } catch (f: Throwable) {
                if (f is VirtualMachineError) throw f
            }
        }
    }
}
