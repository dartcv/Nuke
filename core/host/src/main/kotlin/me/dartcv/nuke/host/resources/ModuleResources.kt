package me.dartcv.nuke.host.resources

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import me.dartcv.nuke.runtime.config.UiLanguage
import me.dartcv.nuke.runtime.loader.ModuleArtifact
import me.dartcv.nuke.runtime.log.Log
import java.util.Locale

sealed interface ModuleResourcesResult {
    data class Ready(val resources: Resources) : ModuleResourcesResult
    data class Mismatch(val expected: String, val found: String?) : ModuleResourcesResult
    data class Failed(val error: Throwable) : ModuleResourcesResult
}

/**
 * Opens the module APK's own resources inside the host process (docs/12 section 6). The APK on disk must carry the
 * build identity of the code that runs; otherwise an updated APK would be paired with old code until the host restarts.
 * Every call opens a fresh instance; call again to change the language.
 */
object ModuleResources {
    private const val BUILD_ID_ASSET = "build-id"

    fun open(context: Context, modulePackage: String, artifact: ModuleArtifact, language: UiLanguage): ModuleResourcesResult = try {
        val resources = load(context, modulePackage, artifact.apkPath, language)
        val found = try {
            resources.assets.open(BUILD_ID_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (_: java.io.IOException) {
            null
        }
        if (!buildIdMatches(artifact.buildId, found)) {
            ModuleResourcesResult.Mismatch(artifact.buildId, found?.trim())
        } else {
            ModuleResourcesResult.Ready(resources)
        }
    } catch (t: Throwable) {
        if (t is VirtualMachineError) throw t
        ModuleResourcesResult.Failed(t)
    }

    /** Only the locale, so everything else keeps following the host; null follows the host's language too. */
    fun overrideFor(language: UiLanguage): Configuration? =
        if (language == UiLanguage.SYSTEM) null else Configuration().apply { setLocale(localeFor(language, Locale.getDefault())) }

    internal fun buildIdMatches(expected: String, asset: String?): Boolean = asset != null && asset.trim() == expected

    internal fun localeFor(language: UiLanguage, system: Locale): Locale = when (language) {
        UiLanguage.SYSTEM -> system
        UiLanguage.ZH_HANS -> Locale.forLanguageTag("zh-Hans")
        UiLanguage.ZH_HANT -> Locale.forLanguageTag("zh-Hant")
        UiLanguage.EN -> Locale.ENGLISH
    }

    private fun primaryLocale(config: Configuration): Locale =
        if (config.locales.isEmpty) Locale.getDefault() else config.locales[0]

    private fun load(context: Context, modulePackage: String, apkPath: String, language: UiLanguage): Resources {
        val ways = listOf({ managed(context, modulePackage, apkPath, language) }, { unmanaged(context, apkPath, language) })
        // Before API 31 a managed instance takes no override, and the system would reset one applied by hand.
        val ordered = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ways else ways.reversed()
        return try {
            ordered[0]()
        } catch (e: Exception) {
            Log.w("module resources: falling back", e)
            ordered[1]()
        }
    }

    /** Known to the system's ResourcesManager, which keeps the override when the host's configuration changes. */
    private fun managed(context: Context, modulePackage: String, apkPath: String, language: UiLanguage): Resources {
        val info = ApplicationInfo().apply {
            packageName = modulePackage
            sourceDir = apkPath
            publicSourceDir = apkPath
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.packageManager.getResourcesForApplication(info, overrideFor(language))
        } else {
            context.packageManager.getResourcesForApplication(info)
        }
    }

    /** An AssetManager of our own, which nothing else reconfigures. */
    private fun unmanaged(context: Context, apkPath: String, language: UiLanguage): Resources {
        val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
        val cookie = AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, apkPath)
        check(cookie != 0) { "Cannot add asset path $apkPath" }
        val host = context.resources
        val config = Configuration(host.configuration)
        config.setLocale(localeFor(language, primaryLocale(config)))
        @Suppress("DEPRECATION") // The only constructor that takes an AssetManager.
        return Resources(assets, host.displayMetrics, config)
    }
}
