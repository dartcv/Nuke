package me.dartcv.nuke.ui

import android.app.Activity
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsEntryTest {
    /** Android 15 delivers new Intents through an overload with a ComponentCaller. */
    @Test fun everyNewIntentOverloadIsHooked() {
        val methods = SettingsEntry.newIntentMethods()
        assertEquals(setOf(2, 3), methods.map { it.parameterCount }.toSet())
        assertTrue(methods.all { it.parameterTypes[0] == Activity::class.java && it.parameterTypes[1] == Intent::class.java })
    }

    /** loadDataWithBaseURL asks for the page itself through a data: URL. */
    @Test fun onlyThePageItselfIsServed() {
        assertTrue(SettingsPage.isLocal("data"))
        for (scheme in listOf("https", "http", "file", "content", null)) assertFalse(SettingsPage.isLocal(scheme))
    }
}
