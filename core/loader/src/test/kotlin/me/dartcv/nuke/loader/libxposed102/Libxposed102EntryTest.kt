package me.dartcv.nuke.loader.libxposed102

import android.app.AppComponentFactory
import android.content.pm.ApplicationInfo
import android.os.Bundle
import me.dartcv.nuke.loader.RecordingProfile
import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.RemovalCapability
import me.dartcv.nuke.runtime.loader.EntryArbiter
import me.dartcv.nuke.runtime.loader.LoaderKind
import io.github.libxposed.api.XposedModuleInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Executable
import java.util.Properties

class Libxposed102EntryTest {
    private object NoBackend : HookBackend {
        override val id = "none"
        override val removal = RemovalCapability.PHYSICAL
        override fun supports(capability: HookCapability) = false
        override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding = throw UnsupportedOperationException()
        override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? = null
        override fun deoptimize(target: Executable) = false
    }

    private val props = Properties()
    private val profile = RecordingProfile()
    private var detached = 0
    private val entry = Libxposed102Entry(
        profile = { profile },
        pid = { 7 },
        arbiter = { EntryArbiter(LoaderKind.LIBXPOSED102, it, props) },
        detachSelf = { detached++ },
        frameworkInfo = { FrameworkFacts("LSPosed", 102, "/data/app/nuke/base.apk", NoBackend) },
    )

    private fun moduleLoaded(process: String) = object : XposedModuleInterface.ModuleLoadedParam {
        override fun isSystemServer() = false
        override fun getProcessName() = process
    }

    private fun packageReady(packageName: String, first: Boolean) = object : XposedModuleInterface.PackageReadyParam {
        override fun getPackageName() = packageName
        override fun getApplicationInfo() = ApplicationInfo()
        override fun isFirstPackage() = first
        override fun getDefaultClassLoader(): ClassLoader = javaClass.classLoader!!
        override fun getClassLoader(): ClassLoader = javaClass.classLoader!!
        override fun getAppComponentFactory() = AppComponentFactory()
    }

    private fun hotReloading() = object : XposedModuleInterface.HotReloadingParam {
        override fun getExtras(): Bundle? = null
        override fun setSavedInstanceState(state: Any?) {}
    }

    @Test fun buildsEnvForTheFirstPackageOfAnInjectedProcess() {
        entry.onModuleLoaded(moduleLoaded("com.tencent.mm:push"))
        entry.onPackageReady(packageReady("com.tencent.mm", first = true))
        val env = profile.ready.single()
        assertEquals(LoaderKind.LIBXPOSED102, env.kind)
        assertEquals("com.tencent.mm:push", env.processName)
        assertEquals(102, env.frameworkApi)
        assertEquals("/data/app/nuke/base.apk", env.artifact.apkPath)
        assertEquals(0, detached)
    }

    @Test fun otherProcessesDetach() {
        entry.onModuleLoaded(moduleLoaded("com.tencent.mm:isolated_process0"))
        assertEquals(1, detached)
        entry.onPackageReady(packageReady("com.tencent.mm", first = true))
        assertEquals(0, profile.ready.size)
    }

    @Test fun claimedProcessIsLeftAlone() {
        EntryArbiter(LoaderKind.XPOSED82, 7, props).claim()
        entry.onModuleLoaded(moduleLoaded("com.tencent.mm"))
        entry.onPackageReady(packageReady("com.tencent.mm", first = true))
        assertEquals(1, detached)
        assertEquals(0, profile.ready.size)
    }

    @Test fun ignoresLaterPackagesAndHotReload() {
        entry.onModuleLoaded(moduleLoaded("com.tencent.mm"))
        entry.onPackageReady(packageReady("com.tencent.mm", first = false))
        assertEquals(0, profile.ready.size)
        assertFalse(entry.onHotReloading(hotReloading()))
    }
}
