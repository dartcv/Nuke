package me.dartcv.nuke.assembly

import android.content.Context
import android.content.res.Resources
import me.dartcv.nuke.BuildConfig
import me.dartcv.nuke.host.resources.ModuleResources
import me.dartcv.nuke.host.resources.ModuleResourcesResult
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.config.UiLanguage
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecorder
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.loader.ModuleArtifact
import me.dartcv.nuke.runtime.log.Log

/** The module's resources in the configured language, installed into [Strings]. Main thread, except [resources]. */
internal class LocalizedResources(private val artifact: ModuleArtifact, private val recorder: FailureRecorder) {
    /** Null until the resources were opened. */
    @Volatile
    var resources: Resources? = null
        private set
    private var language: UiLanguage? = null

    /** True when the strings changed. A failure is recorded and keeps the strings of the previous language. */
    fun setLanguage(context: Context, language: UiLanguage): Boolean {
        if (language == this.language) return false
        this.language = language
        val error = when (val result = ModuleResources.open(context, BuildConfig.APPLICATION_ID, artifact, language)) {
            is ModuleResourcesResult.Ready -> {
                resources = result.resources
                Strings.install(result.resources)
                Log.i("module_resources ready language=${language.key}")
                return true
            }
            is ModuleResourcesResult.Mismatch ->
                IllegalStateException("build id mismatch expected=${result.expected} found=${result.found}")
            is ModuleResourcesResult.Failed -> result.error
        }
        recorder.record(OwnerType.SYSTEM, "module_resources", FailurePhase.STARTUP, error)
        Log.e("module_resources failed", error)
        return false
    }
}
