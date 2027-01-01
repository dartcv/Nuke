package me.dartcv.nuke.backend.lsplant

import java.lang.reflect.Executable
import java.lang.reflect.Method

/**
 * LSPlant inside of libnuke_zygisk.so. That library registers the native methods before it calls the entry
 * (native/zygisk/src/jni.rs), so their names and signatures are fixed there and in app/proguard-rules.pro.
 */
object JniLsplantDriver : LsplantDriver {
    private val callback = LsplantBridge::class.java.getDeclaredMethod("invoke", Array<Any?>::class.java)

    /** Prepares ART for Hooks. Call it once, when this module owns the process. Returns null or why there are none. */
    fun initialize(): String? = nativeInitialize()

    override fun hook(target: Executable, bridge: LsplantBridge): Method? = nativeHook(target, bridge, callback)
    override fun deoptimize(target: Executable): Boolean = nativeDeoptimize(target)

    @JvmStatic private external fun nativeInitialize(): String?
    @JvmStatic private external fun nativeHook(target: Executable, bridge: Any, callback: Method): Method?
    @JvmStatic private external fun nativeDeoptimize(target: Executable): Boolean
}
