package me.dartcv.nuke.feature.api.runtime

import android.app.Activity
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.host.ui.Screen
import java.io.File

/** For tests whose features need nothing: there is no screen, and work is dropped. */
object NoSurroundings : Surroundings {
    override val screen: Screen = object : Screen {
        override val activity: Activity? = null
        override fun toast(text: String) = Unit
        override fun post(delayMs: Long, action: () -> Unit): () -> Unit = {}
        override fun listen(change: (Activity, Boolean) -> Unit): () -> Unit = {}
    }

    override fun folder(id: String): File = throw UnsupportedOperationException()
    override fun dialog(activity: Activity, content: DialogContent, run: (() -> Unit) -> Unit, onGone: () -> Unit): OpenDialog = throw UnsupportedOperationException()
    override fun setOption(id: String, key: String, value: Any?) = throw UnsupportedOperationException()
    override fun openSettings(activity: Activity) = throw UnsupportedOperationException()
    override fun background(action: () -> Unit) = Unit
}
