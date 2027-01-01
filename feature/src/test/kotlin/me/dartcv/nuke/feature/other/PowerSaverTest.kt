package me.dartcv.nuke.feature.other

import android.os.PowerManager
import android.os.PowerManager.WakeLock
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Test

class PowerSaverTest {
    private val int = Int::class.javaPrimitiveType
    private val create = PowerManager::class.java.getMethod("newWakeLock", int, String::class.java)
    private val acquire = WakeLock::class.java.getMethod("acquire", Long::class.javaPrimitiveType)
    private val scope = FakeScope(emptyMap()).install(PowerSaver)

    private fun <T : Any> make(type: Class<T>): T = type.declaredConstructors.first().run {
        isAccessible = true
        type.cast(newInstance(*arrayOfNulls(parameterCount)))
    }

    /** How long the system keeps a lock with [flags] that WeChat wants for [wanted] ms. */
    private fun held(flags: Int, wanted: Long): Long {
        val lock = make(WakeLock::class.java)
        scope.call(create, flags, "tag", receiver = make(PowerManager::class.java)) { lock }
        var time = 0L
        scope.call(acquire, wanted, receiver = lock) { args -> Unit.also { time = args[0] as Long } }
        return time
    }

    @Test fun onlyLocksOfTheProcessorAreShort() {
        assertEquals(5_000L, held(PowerManager.PARTIAL_WAKE_LOCK, 60_000))
        assertEquals(1_000L, held(PowerManager.PARTIAL_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, 1_000))
        assertEquals(60_000L, held(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, 60_000))
    }

    @Test fun oneWithoutAnEndGetsOne() {
        val lock = make(WakeLock::class.java)
        scope.call(create, PowerManager.PARTIAL_WAKE_LOCK, "tag", receiver = make(PowerManager::class.java)) { lock }
        var forever = false
        scope.call(WakeLock::class.java.getMethod("acquire"), receiver = lock) { Unit.also { forever = true } }
        assertEquals(false, forever)
    }
}
