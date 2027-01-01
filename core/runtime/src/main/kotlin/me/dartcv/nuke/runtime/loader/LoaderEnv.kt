package me.dartcv.nuke.runtime.loader

import me.dartcv.nuke.runtime.hook.HookBackend

enum class LoaderKind { XPOSED82, LIBXPOSED102, ZYGISK }

/** [nativeDir] holds the module's native libraries when the class loader does not know where they are (Zygisk). */
class ModuleArtifact(val apkPath: String, val buildId: String, val nativeDir: String? = null)

/** What an entry hands to the application once it owns the process (docs/04 section 4). */
interface LoaderEnv {
    val kind: LoaderKind
    val frameworkName: String

    /** 82 or 102; 0 for Zygisk. */
    val frameworkApi: Int
    val processName: String
    val hostClassLoader: ClassLoader
    val moduleClassLoader: ClassLoader
    val artifact: ModuleArtifact
    val hooks: HookBackend
}

/**
 * Implemented once, in :app. Entries read [hostScope] to filter processes and [buildId] to fill
 * [ModuleArtifact] before calling [onLoaderReady]. [moduleId] is the package of the module's own app.
 */
interface LoaderProfile {
    val moduleId: String
    val hostScope: HostScope
    val buildId: String
    fun onLoaderReady(env: LoaderEnv)
}
