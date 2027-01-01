package me.dartcv.nuke.loader.zygisk

import me.dartcv.nuke.loader.RecordingProfile
import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.InvocationToken
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import me.dartcv.nuke.runtime.loader.EntryArbiter
import me.dartcv.nuke.runtime.loader.LoaderEnv
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.runtime.loader.LoaderProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Executable
import java.nio.file.Files
import java.util.Properties

class ZygiskBootstrapTest {
    /** Stands in for Instrumentation.newApplication(ClassLoader, String, Context). */
    @Suppress("unused", "UNUSED_PARAMETER")
    class Instrumentation {
        fun newApplication(loader: ClassLoader, name: String): String = Hooked.call(this, loader, name) {
            log += "original"
            name
        }
    }

    /** A trampoline for one method, so that the entry's own call of it arrives at the callbacks as well. */
    private object Hooked : HookBackend {
        var callbacks: BackendCallbacks? = null
        override val id = "fake"
        override val removal = RemovalCapability.RETAINED
        override fun supports(capability: HookCapability) = true
        override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding {
            check(this.callbacks == null)
            this.callbacks = callbacks
            return BackendBinding { this.callbacks = null }
        }
        override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? = error("unused")
        override fun deoptimize(target: Executable) = false

        fun call(receiver: Any, vararg args: Any?, original: () -> String): String {
            val outcome = callbacks?.around(BackendFrame(method, receiver, arrayOf(*args))) { Outcome.Returned(original()) }
            return when (outcome) {
                null -> original()
                is Outcome.Returned -> outcome.value as String
                is Outcome.Thrown -> throw outcome.error
            }
        }
    }

    private val props = Properties()
    private val hostLoader = object : ClassLoader(null) {}
    private var initialized = 0

    private fun bootstrap(profile: LoaderProfile, initialize: () -> String? = { null }): ZygiskBootstrap {
        Hooked.callbacks = null
        log.clear()
        return ZygiskBootstrap(
            profile, EntryArbiter(LoaderKind.ZYGISK, 7, props),
            {
                initialized++
                initialize()
            },
            { Hooked }, method,
        )
    }

    @Test fun otherProcessesAreLeftAlone() {
        assertEquals("process is out of scope", bootstrap(RecordingProfile()).start("com.tencent.mm:isolated_process0", "/a"))
        EntryArbiter(LoaderKind.XPOSED82, 7, props).claim()
        assertEquals("process is claimed by another entry", bootstrap(RecordingProfile()).start("com.tencent.mm", "/a"))
        assertEquals(0, initialized)
    }

    @Test fun aFailedInitializationIsReported() {
        assertEquals("LSPlant: x", bootstrap(RecordingProfile()) { "LSPlant: x" }.start("com.tencent.mm", "/a"))
        assertNull(Hooked.callbacks)
    }

    @Test fun theProfileStartsWithTheHostsClassLoader() {
        val profile = RecordingProfile()
        assertNull(bootstrap(profile).start("com.tencent.mm:push", "/cache/nuke-1"))
        assertEquals(0, profile.ready.size)
        assertEquals("app", Instrumentation().newApplication(hostLoader, "app"))
        assertEquals("app2", Instrumentation().newApplication(hostLoader, "app2"))
        val env = profile.ready.single()
        assertSame(hostLoader, env.hostClassLoader)
        assertEquals(LoaderKind.ZYGISK, env.kind)
        assertEquals("com.tencent.mm:push", env.processName)
        assertEquals("/cache/nuke-1/module.apk", env.artifact.apkPath)
        assertEquals("/cache/nuke-1", env.artifact.nativeDir)
        assertEquals(0, env.frameworkApi)
    }

    @Test fun theStartIsNoLongerCountedOnceTheApplicationExists() {
        val dir = Files.createTempDirectory("nuke").toFile()
        val count = File(dir, "starts-com.tencent.mm").apply { writeText("x") }
        bootstrap(RecordingProfile()).start("com.tencent.mm", dir.path)
        assertTrue(count.exists())
        Instrumentation().newApplication(hostLoader, "app")
        assertFalse(count.exists())
        dir.deleteRecursively()
    }

    @Test fun hooksOfTheProfileSeeTheCallThatStartedIt() {
        val profile = object : LoaderProfile {
            override val moduleId = "me.dartcv.nuke"
            override val hostScope = RecordingProfile().hostScope
            override val buildId = "b"
            override fun onLoaderReady(env: LoaderEnv) {
                log += "ready"
                env.hooks.attach(method, object : BackendCallbacks {
                    override fun enter(frame: BackendFrame): InvocationToken = error("unused")
                    override fun exit(frame: BackendFrame, token: InvocationToken) = error("unused")
                    override fun around(frame: BackendFrame, proceed: (Array<Any?>) -> Outcome): Outcome {
                        log += "before"
                        return proceed(frame.arguments).also { log += "after" }
                    }
                })
            }
        }
        bootstrap(profile).start("com.tencent.mm", "/a")
        assertEquals("app", Instrumentation().newApplication(hostLoader, "app"))
        assertEquals(listOf("ready", "before", "original", "after"), log)
    }

    @Test fun theHostStartsWithoutABrokenProfile() {
        val profile = object : LoaderProfile {
            override val moduleId = "me.dartcv.nuke"
            override val hostScope = RecordingProfile().hostScope
            override val buildId = "b"
            override fun onLoaderReady(env: LoaderEnv) = throw LinkageError("broken")
        }
        bootstrap(profile).start("com.tencent.mm", "/a")
        assertEquals("app", Instrumentation().newApplication(hostLoader, "app"))
        assertEquals(listOf("original"), log)
    }

    private companion object {
        val log = mutableListOf<String>()
        val method = Instrumentation::class.java.getMethod("newApplication", ClassLoader::class.java, String::class.java)
    }
}
