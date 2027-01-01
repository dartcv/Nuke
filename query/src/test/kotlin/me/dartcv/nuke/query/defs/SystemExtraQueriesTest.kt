package me.dartcv.nuke.query.defs

import org.junit.Assert.assertTrue
import org.junit.Test

class SystemExtraQueriesTest {
    /** android.app.ActivityThread up to Android 8.1, with the types that matter. */
    @Suppress("unused", "UNUSED_PARAMETER")
    private class OldThread {
        private fun handleLaunchActivity(record: Any, intent: String?, reason: String) = Unit
    }

    /** The same since Android 14. */
    @Suppress("unused", "UNUSED_PARAMETER")
    private class NewThread {
        fun handleLaunchActivity(record: Any, actions: Any, device: Int, intent: String?): Thread? = null
    }

    @Test fun findsTheLaunchWhateverItReturns() {
        for (type in listOf(OldThread::class.java, NewThread::class.java)) {
            val method = type.declaredMethods.single { it.name == "handleLaunchActivity" }
            assertTrue(type.simpleName, SystemExtraQueries.LaunchActivity.pattern.matches(method))
        }
    }
}
