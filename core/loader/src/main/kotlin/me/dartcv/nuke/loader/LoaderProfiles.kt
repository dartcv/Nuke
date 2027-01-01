package me.dartcv.nuke.loader

import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.loader.LoaderEnv
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.runtime.loader.LoaderProfile
import me.dartcv.nuke.runtime.loader.ModuleArtifact

internal object LoaderProfiles {
    const val APPLICATION_PROFILE = "me.dartcv.nuke.assembly.ApplicationLoaderProfile"
    private const val ACTIVATION = "me.dartcv.nuke.assembly.Activation"

    /** Loads the :app profile by name in the entry's own class loader; :core:loader cannot depend on :app. */
    fun application(): LoaderProfile =
        Class.forName(APPLICATION_PROFILE, true, LoaderProfiles::class.java.classLoader)
            .getDeclaredConstructor()
            .newInstance() as LoaderProfile

    /** Tells the module's own app that [framework] loads the module. [app] is its class loader, not the entry's own. */
    fun reportActivation(app: ClassLoader, framework: String) {
        Class.forName(ACTIVATION, true, app).getMethod("report", String::class.java).invoke(null, framework)
    }
}

internal class EntryEnv(
    override val kind: LoaderKind,
    override val frameworkName: String,
    override val frameworkApi: Int,
    override val processName: String,
    override val hostClassLoader: ClassLoader,
    override val moduleClassLoader: ClassLoader,
    override val artifact: ModuleArtifact,
    override val hooks: HookBackend,
) : LoaderEnv
