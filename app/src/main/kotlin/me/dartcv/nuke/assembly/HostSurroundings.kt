package me.dartcv.nuke.assembly

import android.app.Activity
import android.app.Application
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.feature.api.runtime.Surroundings
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.host.ui.HostScreen
import me.dartcv.nuke.host.ui.Screen
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.ui.UiEnvironment
import me.dartcv.nuke.ui.show

/** What features get in WeChat's process; [files] holds one folder per feature. */
internal class HostSurroundings(application: Application, private val files: File, private val config: ConfigStore) : Surroundings {
    override val screen: Screen = HostScreen(application)

    /** Without work there are no threads. */
    private val workers = ThreadPoolExecutor(WORKERS, WORKERS, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "nuke-worker") }
        .apply { allowCoreThreadTimeOut(true) }

    override fun folder(id: String): File = File(files, id).apply { mkdirs() }

    override fun dialog(activity: Activity, content: DialogContent, run: (() -> Unit) -> Unit, onGone: () -> Unit): OpenDialog =
        checkNotNull(UiEnvironment.current) { "Only the main process shows dialogs" }.show(activity, content, run, onGone)

    override fun setOption(id: String, key: String, value: Any?) = workers.execute { config.setOption(id, key, value) }

    override fun openSettings(activity: Activity) {
        UiEnvironment.current?.open?.invoke(activity)
    }

    override fun background(action: () -> Unit) = workers.execute(action)

    private companion object {
        const val WORKERS = 4
    }
}

/** [value] is as `OptionValues.toJson` gives it; config.json reads integers back as Long. */
internal fun ConfigStore.setOption(feature: String, key: String, value: Any?) {
    update {
        val settings = it.features[feature] ?: FeatureSettings()
        it.copy(features = it.features + (feature to settings.copy(options = settings.options + (key to if (value is Int) value.toLong() else value))))
    }
}
