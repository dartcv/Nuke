package me.dartcv.nuke.ui

import android.app.Activity
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLauncherTest {
    private class FakeIntent(var wanted: Boolean, private val broken: Boolean = false) : Intent() {
        override fun getBooleanExtra(name: String?, defaultValue: Boolean): Boolean {
            if (broken) throw RuntimeException("bad parcel")
            return if (name == SettingsLauncher.EXTRA) wanted else defaultValue
        }

        override fun removeExtra(name: String?) {
            if (name == SettingsLauncher.EXTRA) wanted = false
        }
    }

    private class FakeActivity(private val finishing: Boolean = false) : Activity() {
        override fun isFinishing() = finishing
    }

    private val opened = mutableListOf<Activity>()
    private var closes = 0
    private lateinit var userCloses: () -> Unit
    private var failing = false
    private var closeFails = false
    private val failures = mutableListOf<Throwable>()
    private val launcher = SettingsLauncher({ _, e -> failures += e }) { activity, onClosed ->
        if (failing) throw UnsatisfiedLinkError("no WebView")
        opened += activity
        userCloses = onClosed
        AutoCloseable {
            closes++
            if (closeFails) error("close")
        }
    }
    private val main = FakeActivity()

    private fun request(activity: Activity = main, intent: Intent? = FakeIntent(true)) {
        launcher.onIntent(intent)
        launcher.onResumed(activity)
    }

    @Test fun opensOnceForTheExtra() {
        val intent = FakeIntent(true)
        launcher.onIntent(intent)
        assertEquals(0, opened.size)
        launcher.onResumed(main)
        launcher.onResumed(main)
        assertEquals(listOf<Activity>(main), opened)
        assertFalse(intent.wanted)
    }

    @Test fun ignoresOtherIntents() {
        request(intent = FakeIntent(false))
        request(intent = null)
        request(intent = FakeIntent(true, broken = true))
        assertEquals(0, opened.size)
    }

    @Test fun secondIntentKeepsOneDialog() {
        request()
        request()
        assertEquals(1, opened.size)
        userCloses()
        launcher.onResumed(main)
        assertEquals(1, opened.size)
        request()
        assertEquals(2, opened.size)
    }

    @Test fun finishingActivityIsSkipped() {
        request(FakeActivity(finishing = true))
        assertEquals(0, opened.size)
        launcher.onResumed(main)
        assertEquals(1, opened.size)
    }

    @Test fun destroyedActivityHandsTheDialogOn() {
        request()
        launcher.onDestroyed(FakeActivity())
        assertEquals(0, closes)
        launcher.onDestroyed(main)
        assertEquals(1, closes)
        val next = FakeActivity()
        launcher.onResumed(next)
        assertEquals(listOf<Activity>(main, next), opened)
    }

    @Test fun failingCloseDoesNotBlockTheNextDialog() {
        closeFails = true
        request()
        launcher.onDestroyed(main)
        launcher.onResumed(FakeActivity())
        assertEquals(2, opened.size)
        assertEquals(1, failures.size)
    }

    @Test fun openFailureIsContained() {
        failing = true
        request()
        launcher.onResumed(main)
        failing = false
        launcher.onResumed(main)
        assertTrue(opened.isEmpty())
        assertEquals(1, failures.size)
        request()
        assertEquals(1, opened.size)
    }
}
