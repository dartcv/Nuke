package me.dartcv.nuke.assembly

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/** The host's main thread; posted work keeps its order. */
internal class MainThread {
    private val handler = Handler(Looper.getMainLooper())

    fun post(action: () -> Unit) {
        handler.post(action)
    }

    /** Runs [action] after everything posted before it and waits; rethrows what it throws. */
    fun <T> runAndWait(action: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return action()
        val task = FutureTask(action)
        handler.post(task)
        try {
            return task.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
}
