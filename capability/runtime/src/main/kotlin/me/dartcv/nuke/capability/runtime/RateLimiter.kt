package me.dartcv.nuke.capability.runtime

/** Counts what happened to each key within the last [windowNanos]. */
internal class SlidingCounter(private val windowNanos: Long) {
    private val times = HashMap<Any, ArrayDeque<Long>>()

    /** Counts one more at [now] unless that would exceed [limit]. */
    @Synchronized
    fun tryAdd(key: Any, limit: Int, now: Long): Boolean {
        val recent = recent(key, now)
        if (recent.size >= limit) return false
        recent += now
        return true
    }

    /** Counts one more at [now] and returns the count. */
    @Synchronized
    fun add(key: Any, now: Long): Int = recent(key, now).apply { add(now) }.size

    @Synchronized
    fun forget(key: Any) {
        times -= key
    }

    private fun recent(key: Any, now: Long): ArrayDeque<Long> = times.getOrPut(key) { ArrayDeque() }.apply {
        while (isNotEmpty() && now - first() >= windowNanos) removeFirst()
    }
}
