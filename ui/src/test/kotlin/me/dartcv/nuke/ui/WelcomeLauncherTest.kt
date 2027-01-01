package me.dartcv.nuke.ui

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeLauncherTest {
    private class FakeActivity(private val finishing: Boolean = false) : Activity() {
        override fun isFinishing() = finishing
    }

    private var needed = true
    private var failing = false
    private var closeFails = false
    private val opened = mutableListOf<Activity>()
    private val closed = mutableListOf<Activity>()
    private var gone = 0
    private val failures = mutableListOf<Throwable>()
    private lateinit var userCloses: () -> Unit
    private val launcher = WelcomeLauncher(
        needed = { needed },
        onFailure = { _, e -> failures += e },
        onGone = { gone++ },
        open = { activity, onClosed ->
            if (failing) throw UnsatisfiedLinkError("no WebView")
            opened += activity
            userCloses = onClosed
            AutoCloseable {
                closed += activity
                onClosed()
                if (closeFails) error("close")
            }
        },
    )
    private val main = FakeActivity()

    @Test fun opensOnceWhileTheSettingAsksForIt() {
        launcher.onResumed(main)
        launcher.onResumed(main)
        assertEquals(listOf<Activity>(main), opened)
        assertEquals(0, gone)
    }

    @Test fun skipsWhenItIsNotNeeded() {
        needed = false
        launcher.onResumed(main)
        assertTrue(opened.isEmpty())
    }

    @Test fun aPauseMovesItToTheNextActivityWithoutAnsweringIt() {
        launcher.onResumed(main)
        launcher.onPaused(main)
        assertEquals(listOf<Activity>(main), closed)
        assertEquals(0, gone)
        val next = FakeActivity()
        launcher.onResumed(next)
        assertEquals(listOf<Activity>(main, next), opened)
        assertEquals(0, gone)
    }

    @Test fun aSecondActivityReplacesTheFirst() {
        launcher.onResumed(main)
        val next = FakeActivity()
        launcher.onResumed(next)
        assertEquals(listOf<Activity>(main), closed)
        assertEquals(listOf<Activity>(main, next), opened)
        assertEquals(0, gone)
    }

    @Test fun answeringItCallsGoneOnce() {
        launcher.onResumed(main)
        userCloses()
        userCloses()
        assertEquals(1, gone)
        needed = false
        launcher.onResumed(main)
        assertEquals(listOf<Activity>(main), opened)
    }

    @Test fun finishingActivityIsSkipped() {
        launcher.onResumed(FakeActivity(finishing = true))
        assertTrue(opened.isEmpty())
        launcher.onResumed(main)
        assertEquals(listOf<Activity>(main), opened)
    }

    @Test fun openFailureIsContainedAndDoesNotRetry() {
        failing = true
        launcher.onResumed(main)
        assertEquals(1, failures.size)
        assertEquals(1, gone)
        failing = false
        launcher.onResumed(FakeActivity())
        assertTrue(opened.isEmpty())
    }

    @Test fun failingCloseDoesNotBlockTheNextActivity() {
        closeFails = true
        launcher.onResumed(main)
        launcher.onPaused(main)
        assertEquals(1, failures.size)
        val next = FakeActivity()
        launcher.onResumed(next)
        assertEquals(listOf<Activity>(main, next), opened)
    }
}
