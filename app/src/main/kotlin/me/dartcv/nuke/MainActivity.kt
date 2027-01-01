package me.dartcv.nuke

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import me.dartcv.nuke.assembly.Activation
import me.dartcv.nuke.assembly.AndroidLogSink
import me.dartcv.nuke.assembly.AppBridgeBackend
import me.dartcv.nuke.assembly.BUILD_ID
import me.dartcv.nuke.assembly.HOST_SCOPE
import me.dartcv.nuke.assembly.OwnAppEndpoints
import me.dartcv.nuke.assembly.UiSettings
import me.dartcv.nuke.assembly.linkEndpoint
import me.dartcv.nuke.assembly.openLink
import me.dartcv.nuke.assembly.toJson
import me.dartcv.nuke.host.resources.ModuleResources
import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.host.ui.FilePicker
import me.dartcv.nuke.i18n.StringTable
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.config.UiLanguage
import me.dartcv.nuke.runtime.log.Log
import me.dartcv.nuke.ui.PicturePicker
import me.dartcv.nuke.ui.SettingsLauncher
import me.dartcv.nuke.ui.SettingsPage
import java.io.File
import kotlin.concurrent.thread

/** The module's own app (docs/10 section 9): whether the module works, how to enable it, and a way into the host's settings. */
class MainActivity : Activity() {
    private var page: SettingsPage? = null
    private lateinit var backend: AppBridgeBackend
    private var stopListening = {}

    @Volatile
    private var spoken: UiLanguage? = null
    private val launcher by lazy { ComponentName(this, "me.dartcv.nuke.MainActivityLauncher") }
    private val files by lazy { FilePicker(null, File(cacheDir, "picked")) { thread(name = "nuke-files", block = it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.sink = AndroidLogSink
        // Only how this page looks; what the host's page has is in the host's data.
        val config = ConfigStore(AtomicFile(File(filesDir, "config.json")), writable = true)
        speak(config.current.language)
        val info = mapOf("version" to BuildConfig.VERSION_NAME, "buildId" to BUILD_ID, "buildType" to BuildConfig.BUILD_TYPE)
        val own = OwnAppEndpoints(
            { Activation.read(packageManager) }, ::isIconShown, ::showIcon, ::openHost, ::exportApk,
            UiSettings(config, File(filesDir, "background")) {}.endpoints + linkEndpoint(::openLink),
        )
        backend = AppBridgeBackend(
            { own.endpoints.toJson() }, own::call, info, { config.current.language.key }, { StringTable.keys.associateWith { Strings.byName(it) } },
        )
        config.addListener { changed ->
            if (speak(changed.language)) backend.emit("i18n.changed")
            backend.emit("config.changed")
        }
        stopListening = Activation.listen { backend.emit("status.changed") }
        val pictures = PicturePicker(files)
        page = SettingsPage(this, backend, assets, { config.current.theme.night }, BuildConfig.DEBUG, "standalone", window, pictures, restart = null, question = null, ::finish)
            .also { setContentView(it.view) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Replaces onBackPressed, which the system no longer calls for apps that target API 36 or later.
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { page?.back() }
        }
    }

    /** The scope may have been changed in the framework's manager. */
    override fun onResume() {
        super.onResume()
        backend.emit("status.changed")
    }

    override fun onDestroy() {
        stopListening()
        page?.close()
        super.onDestroy()
    }

    /** Android 12 and older; later versions use the callback registered in [onCreate]. */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        page?.back() ?: finish()
    }

    /** The APK is a Zygisk module as it is (docs/04 section 8). */
    private fun exportApk(): Boolean = try {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "nuke-${BuildConfig.VERSION_NAME}.zip")
        startActivityForResult(intent, EXPORT)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (files.take(requestCode, resultCode, data, this)) return
        val target = data?.data
        if (requestCode != EXPORT || resultCode != RESULT_OK || target == null) return
        val app = applicationContext
        thread(name = "nuke-export") {
            val message = try {
                checkNotNull(app.contentResolver.openOutputStream(target, "wt")) { "No stream" }.use { out ->
                    File(app.applicationInfo.sourceDir).inputStream().use { it.copyTo(out) }
                }
                "web_export_done"
            } catch (e: Exception) {
                Log.e("export failed", e)
                "web_export_failed"
            }
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, Strings.byName(message), Toast.LENGTH_LONG).show() }
        }
    }

    /** Any thread. False when the texts are in [language] already. */
    private fun speak(language: UiLanguage): Boolean {
        if (language == spoken) return false
        spoken = language
        val change = ModuleResources.overrideFor(language)
        Strings.install(if (change == null) resources else createConfigurationContext(change).resources)
        return true
    }

    private fun isIconShown() = packageManager.getComponentEnabledSetting(launcher) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    private fun showIcon(shown: Boolean) = packageManager.setComponentEnabledSetting(
        launcher,
        if (shown) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
    )

    private fun openHost(): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(HOST_SCOPE.packageName) ?: return false
        startActivity(intent.putExtra(SettingsLauncher.EXTRA, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private companion object {
        const val EXPORT = 1
    }
}
