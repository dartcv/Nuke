package me.dartcv.nuke.loader

import me.dartcv.nuke.runtime.loader.HostScope
import me.dartcv.nuke.runtime.loader.LoaderEnv
import me.dartcv.nuke.runtime.loader.LoaderProfile

class RecordingProfile : LoaderProfile {
    override val moduleId = "me.dartcv.nuke"
    override val hostScope = HostScope("com.tencent.mm", setOf("isolated_process"))
    override val buildId = "test+1"
    val ready = mutableListOf<LoaderEnv>()
    override fun onLoaderReady(env: LoaderEnv) {
        ready += env
    }
}

/** Framework parameter classes in the API jars have stub constructors that throw; tests skip them. */
@Suppress("UNCHECKED_CAST")
fun <T> allocate(type: Class<T>): T {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type) as T
}
