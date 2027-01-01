package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.EventSubscription
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Carries events from hooks to listeners on one thread (docs/05 section 9). */
internal class EventBus(private val threads: Threads, private val observer: RuntimeObserver) {
    private class Listener(val caller: Caller, val callback: (Any) -> Unit) {
        @Volatile var active = true
    }

    private class Queued(val id: String, val event: Any)

    private val listeners = ConcurrentHashMap<String, CopyOnWriteArrayList<Listener>>()
    private val queue = ArrayDeque<Queued>()
    private val dropped = LinkedHashMap<String, Int>()
    private var draining = false

    fun subscribe(id: String, caller: Caller, callback: (Any) -> Unit): EventSubscription {
        val listener = Listener(caller, callback)
        val all = listeners.getOrPut(id) { CopyOnWriteArrayList() }
        all += listener
        return EventSubscription {
            listener.active = false
            all -= listener
        }
    }

    /** Only queues, since it runs inside WeChat's calls. */
    fun emit(id: String, event: Any) {
        if (listeners[id].isNullOrEmpty()) return
        synchronized(queue) {
            // Counted for each event, so that a flood of messages does not push out rarer events.
            if (queue.count { it.id == id } == CAPACITY) {
                queue.removeAt(queue.indexOfFirst { it.id == id })
                dropped[id] = (dropped[id] ?: 0) + 1
            }
            queue += Queued(id, event)
            if (draining) return
            draining = true
        }
        try {
            threads.events(::drain)
        } catch (e: Exception) {
            // The caller is a hook. What is queued goes out with the next event.
            synchronized(queue) { draining = false }
            observer.eventsRefused(e)
        }
    }

    private fun drain() {
        while (true) {
            val (next, lost) = synchronized(queue) {
                val lost = dropped.toMap()
                dropped.clear()
                val next = queue.removeFirstOrNull()
                if (next == null) draining = false
                next to lost
            }
            for ((id, count) in lost) observer.eventsDropped(id, count)
            deliver(next ?: return)
        }
    }

    private fun deliver(next: Queued) {
        for (listener in listeners[next.id].orEmpty()) {
            if (!listener.active) continue
            try {
                listener.callback(next.event)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) {
                    // The next event starts a new run.
                    synchronized(queue) { draining = false }
                    throw t
                }
                observer.listenerFailed(next.id, listener.caller, t)
            }
        }
    }

    companion object {
        const val CAPACITY = 256
    }
}
