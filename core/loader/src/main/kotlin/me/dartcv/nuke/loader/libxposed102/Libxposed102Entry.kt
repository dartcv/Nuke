package me.dartcv.nuke.loader.libxposed102

import android.os.Process
import me.dartcv.nuke.backend.libxposed102.Libxposed102Backend
import me.dartcv.nuke.loader.EntryEnv
import me.dartcv.nuke.loader.LoaderProfiles
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.loader.EntryArbiter
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.runtime.loader.LoaderProfile
import me.dartcv.nuke.runtime.loader.ModuleArtifact
import me.dartcv.nuke.runtime.log.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/** Framework facts read once the entry owns the process; injected in tests. */
internal data class FrameworkFacts(val name: String, val api: Int, val moduleApk: String, val hooks: HookBackend)

/** libxposed API 102 entry, listed in META-INF/xposed/java_init.list (docs/04 section 6). */
class Libxposed102Entry internal constructor(
    profile: () -> LoaderProfile,
    private val pid: () -> Int,
    private val arbiter: (Int) -> EntryArbiter,
    private val detachSelf: (Libxposed102Entry) -> Unit,
    private val frameworkInfo: (Libxposed102Entry) -> FrameworkFacts,
) : XposedModule() {
    constructor() : this(
        LoaderProfiles::application,
        Process::myPid,
        { EntryArbiter(LoaderKind.LIBXPOSED102, it) },
        { it.detach() },
        { FrameworkFacts(it.frameworkName, it.apiVersion, it.moduleApplicationInfo.sourceDir, Libxposed102Backend(it)) },
    )

    private val profile by lazy(profile)
    private var moduleLoaded = false
    private var processName: String? = null
    private var ready = false

    @Synchronized
    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        if (moduleLoaded) return
        moduleLoaded = true
        if (param.isSystemServer || !profile.hostScope.accepts(param.processName)) {
            detachSelf(this)
            return
        }
        if (!arbiter(pid()).claim()) {
            Log.i("libxposed102 skipped: process already claimed")
            detachSelf(this)
            return
        }
        processName = param.processName
    }

    @Synchronized
    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val process = processName ?: return
        if (ready || !param.isFirstPackage || !profile.hostScope.accepts(param.packageName, process)) return
        ready = true
        val facts = frameworkInfo(this)
        profile.onLoaderReady(
            EntryEnv(
                kind = LoaderKind.LIBXPOSED102,
                frameworkName = facts.name,
                frameworkApi = facts.api,
                processName = process,
                hostClassLoader = param.classLoader,
                moduleClassLoader = Libxposed102Entry::class.java.classLoader!!,
                artifact = ModuleArtifact(facts.moduleApk, profile.buildId),
                hooks = facts.hooks,
            ),
        )
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean = false
}
