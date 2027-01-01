package me.dartcv.nuke.host.lifecycle

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.startup.StartupPhase
import me.dartcv.nuke.runtime.startup.StartupTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HostLifecycleTest {
    private val hooks = RecordingHooks()
    private val timeline = StartupTimeline { _, _, _ -> }
    private val newApp = Instrumentation::class.java.getDeclaredMethod(
        "newApplication", ClassLoader::class.java, String::class.java, Context::class.java,
    )
    private val onCreate = Instrumentation::class.java.getDeclaredMethod("callApplicationOnCreate", Application::class.java)
    private val onResume = Instrumentation::class.java.getDeclaredMethod("callActivityOnResume", Activity::class.java)

    private fun created(app: Application?, outcome: Outcome = Outcome.Returned(app)) =
        hooks.fireAfter(newApp, receiver = Instrumentation(), args = arrayOf(null, "com.ss.App", null), outcome = outcome)

    @Test fun applicationAttachReachesAttachOnce() {
        val lc = HostLifecycle(hooks, timeline, trackFirstFrame = true).also { it.install() }
        created(null, Outcome.Thrown(RuntimeException()))
        assertNull(timeline.reached)
        val app = Application()
        created(app)
        assertEquals(StartupPhase.ATTACH, timeline.reached)
        assertSame(app, lc.application)
        assertEquals(0, hooks.subscriberCount(newApp))
    }

    @Test fun resumeKeepsWatchingUntilADraw() {
        val lc = HostLifecycle(hooks, timeline, trackFirstFrame = true).also { it.install() }
        hooks.fireAfter(onResume, receiver = Instrumentation(), args = arrayOf(Activity()))
        hooks.fireAfter(onResume, receiver = Instrumentation(), args = arrayOf(Activity()))
        assertTrue(lc.activityResumed)
        assertEquals(1, hooks.subscriberCount(onResume))
    }

    @Test fun onCreateBoundsCriticalAndEarly() {
        HostLifecycle(hooks, timeline, trackFirstFrame = false).install()
        val app = Application()
        created(app)
        hooks.fireBefore(onCreate, receiver = Instrumentation(), args = arrayOf(Application()))
        assertEquals(StartupPhase.ATTACH, timeline.reached)
        hooks.fireBefore(onCreate, receiver = Instrumentation(), args = arrayOf(app))
        assertEquals(StartupPhase.CRITICAL, timeline.reached)
        hooks.fireAfter(onCreate, receiver = Instrumentation(), args = arrayOf(app), outcome = Outcome.Thrown(RuntimeException()))
        assertEquals(StartupPhase.CRITICAL, timeline.reached)
        hooks.fireAfter(onCreate, receiver = Instrumentation(), args = arrayOf(app), outcome = Outcome.Returned(null))
        assertEquals(StartupPhase.EARLY, timeline.reached)
    }

    @Test fun firstFrameIsTrackedOnlyWhenAsked() {
        HostLifecycle(hooks, timeline, trackFirstFrame = false).install()
        assertEquals(0, hooks.subscriberCount(onResume))
        val other = RecordingHooks()
        HostLifecycle(other, StartupTimeline { _, _, _ -> }, trackFirstFrame = true).install()
        assertEquals(1, other.subscriberCount(onResume))
    }
}
