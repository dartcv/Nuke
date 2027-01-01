package me.dartcv.nuke.loader.xposed82

import android.os.Process
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import me.dartcv.nuke.backend.xposed82.FrameworkXposed82Driver
import me.dartcv.nuke.backend.xposed82.Xposed82Backend
import me.dartcv.nuke.loader.EntryEnv
import me.dartcv.nuke.loader.LoaderProfiles
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.loader.EntryArbiter
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.runtime.loader.LoaderProfile
import me.dartcv.nuke.runtime.loader.ModuleArtifact
import me.dartcv.nuke.runtime.log.Log

/** XP82 entry, listed in assets/xposed_init. Filters, arbitrates, builds the env, hands over (docs/04 section 6). */
class Xposed82Entry internal constructor(
    profile: () -> LoaderProfile,
    private val pid: () -> Int,
    private val arbiter: (Int) -> EntryArbiter,
    private val backend: () -> HookBackend,
    private val framework: () -> Pair<String, Int>,
    private val report: (app: ClassLoader, framework: String) -> Unit,
) : IXposedHookZygoteInit, IXposedHookLoadPackage {
    constructor() : this(
        LoaderProfiles::application,
        Process::myPid,
        { EntryArbiter(LoaderKind.XPOSED82, it) },
        { Xposed82Backend(FrameworkXposed82Driver()) },
        { legacyFrameworkName() to 82 },
        LoaderProfiles::reportActivation,
    )

    private val profile by lazy(profile)
    private var modulePath: String? = null
    private var attempted = false

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        modulePath = startupParam.modulePath
    }

    @Synchronized
    override fun handleLoadPackage(param: XC_LoadPackage.LoadPackageParam) {
        if (attempted || !param.isFirstApplication) return
        val profile = profile
        if (param.packageName == profile.moduleId) return reportSelf(param)
        if (!profile.hostScope.accepts(param.packageName, param.processName)) return
        attempted = true
        if (!arbiter(pid()).claim()) {
            Log.i("xposed82 skipped: process already claimed")
            return
        }
        val (name, api) = framework()
        profile.onLoaderReady(
            EntryEnv(
                kind = LoaderKind.XPOSED82,
                frameworkName = name,
                frameworkApi = api,
                processName = param.processName,
                hostClassLoader = param.classLoader,
                moduleClassLoader = Xposed82Entry::class.java.classLoader!!,
                artifact = ModuleArtifact(modulePath.orEmpty(), profile.buildId),
                hooks = backend(),
            ),
        )
    }

    /** The module's own app is no host. It only learns this way that a framework loads the module. */
    private fun reportSelf(param: XC_LoadPackage.LoadPackageParam) = try {
        report(param.classLoader, framework().first)
    } catch (e: ReflectiveOperationException) {
        Log.w("xposed82 activation not reported", e)
    } catch (e: LinkageError) {
        Log.w("xposed82 activation not reported", e)
    }
}

private fun legacyFrameworkName(): String {
    val bridge = XposedBridge::class.java
    if (bridge.name != "de.robv.android.xposed.XposedBridge") return "LSPosed"
    val tag = try {
        bridge.getDeclaredField("TAG").apply { isAccessible = true }.get(null) as? String
    } catch (_: ReflectiveOperationException) {
        null
    }
    return when {
        tag == null -> "Xposed"
        tag.startsWith("LSPosed") -> "LSPosed"
        tag.startsWith("EdXposed") -> "EdXposed"
        else -> "Xposed"
    }
}
