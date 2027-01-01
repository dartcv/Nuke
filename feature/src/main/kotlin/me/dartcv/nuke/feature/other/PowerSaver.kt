package me.dartcv.nuke.feature.other

import android.os.PowerManager
import android.os.PowerManager.WakeLock
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg
import java.util.Collections
import java.util.WeakHashMap

/**
 * WeChat may keep the processor awake for a few seconds at a time only. Android itself keeps it awake while sound plays or is
 * recorded, so calls go on. What keeps the screen on or turns it off at the ear stays as it is.
 */
@Feature(id = "other.power_saver", category = Category.OTHER, stage = Stage.CRITICAL, process = [ProcessKind.MAIN, ProcessKind.OTHER])
object PowerSaver : FeatureEntry {
    val seconds = intOption(default = 5, range = 1..60)

    /** The part of the flags that says what a lock keeps awake. */
    private const val LEVEL = 0xffff

    override fun FeatureScope.install() {
        val int = Int::class.javaPrimitiveType
        val locks = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WakeLock, Boolean>()))
        fun limit() = config[seconds] * 1000L

        after(PowerManager::class.java.getMethod("newWakeLock", int, String::class.java)) {
            if (arg<Int>(0) and LEVEL == PowerManager.PARTIAL_WAKE_LOCK) ((outcome as? Outcome.Returned)?.value as? WakeLock)?.let(locks::add)
        }
        before(WakeLock::class.java.getMethod("acquire")) {
            val lock = receiver as WakeLock
            if (lock !in locks) return@before
            lock.acquire(limit())
            returnEarly(null)
        }
        before(WakeLock::class.java.getMethod("acquire", Long::class.javaPrimitiveType)) {
            if (receiver in locks) args[0] = minOf(arg<Long>(0), limit())
        }
        // Its time may be over before WeChat gives it back, for which old versions of Android throw.
        before(WakeLock::class.java.getMethod("release", int)) {
            val lock = receiver as WakeLock
            if (lock in locks && !lock.isHeld) returnEarly(null)
        }
    }
}
