package me.dartcv.nuke.feature.media

import android.app.Activity
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.BoolOption
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.chat.onHold
import me.dartcv.nuke.feature.common.MessageFile
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.message.addToMessageMenu
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.ui.FilePicker
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Files of the user's in packs over the lower part of a chat, which the page draws. New ones come from Android's page for files, or from
 * the menu of a message. Needs what [onHold], [addToMessageMenu] and [MessageFiles] need, and [SendMessage].
 */
internal abstract class FilesPanel(private val scope: FeatureScope, private val title: Int, private val switches: Map<String, BoolOption>) {
    protected abstract val kind: FileTray.Kind

    /** The kind of files to choose from, such as "audio" with a star behind the slash. */
    protected abstract val accepts: String
    protected abstract fun contentOf(file: File): Element

    /** Whether WeChat will take it. Waits for the disk. */
    protected abstract fun fits(file: File): Boolean

    /** A data URL; null when it has none. */
    protected open fun pictureOf(file: File): String? = null

    /** In ms; null when that is not known. */
    protected open fun lengthOf(file: File): Int? = null
    protected open fun play(file: File): Int = throw IOException("It makes no sound")
    protected open fun stop() = Unit

    private val saved = SavedFiles(scope.folder)
    private val picker = FilePicker(scope.hooks, File(scope.folder, "picked")) { scope.background(it) }

    /** Main thread. */
    private var open: OpenDialog? = null

    /** Until WeChat ends. */
    @Volatile
    private var shown = FileTray.FIRST

    fun install(button: ChatButton, messageType: Int, menuTitle: Int) = with(scope) {
        onHold(button, title, ::open)
        val files = MessageFiles(this)
        addToMessageMenu(menuTitle, "add", fits = { it.type == messageType }) { message ->
            choosePack { pack ->
                ui.toast(if (files.of(message)?.use { keep(pack, message, it) } == true) R.string.notice_panel_saved else R.string.notice_save_missing)
            }
        }
        config.onChange { open?.refresh() }
        onClose(::stop)
    }

    /** Asks for a pack only if there are several. [then] may wait. */
    private fun choosePack(then: (pack: String) -> Unit) = scope.background {
        val packs = saved.packs().map(FileTray.Pack::id)
        if (packs.size == 1) return@background then(packs[0])
        scope.post {
            scope.ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.dialog_panel_pack),
                    items = packs.map { if (it == FileTray.FIRST) Strings.get(R.string.web_tray_first) else it },
                    buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                    onItem = { scope.background { then(packs[it]) } },
                )
            }
        }
    }

    private fun keep(pack: String, message: StoredMessage, file: MessageFile): Boolean = try {
        saved.add(pack, SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date(message.createTime)) + "." + file.type.extension, file::copyTo)
        true
    } catch (_: IOException) {
        false
    }

    /** Main thread. */
    internal fun open(activity: Activity, peer: Peer) {
        open?.close()
        open = scope.ui.dialog {
            DialogContent(title = Strings.get(title), tray = Tray(activity, peer), buttons = emptyList(), onCancel = ::stop)
        }
    }

    /** Main thread. */
    private fun choose(activity: Activity, pack: String) {
        var refused = 0
        picker.pickMany(activity, accepts, MOST_BYTES, { if (it != FilePicker.Result.Cancelled && !take(it, pack)) refused++ }) {
            if (refused > 0) scope.ui.toast(R.string.notice_panel_refused, refused)
            scope.post { open?.refresh() }
        }
    }

    private fun take(result: FilePicker.Result, pack: String): Boolean = try {
        result is FilePicker.Result.Picked && fits(result.file) && saved.add(pack, result.name) { out -> result.file.inputStream().use { it.copyTo(out) } }.exists()
    } catch (_: IOException) {
        false
    }

    private inner class Tray(private val activity: Activity, private val peer: Peer) : FileTray {
        override val kind get() = this@FilesPanel.kind
        override var shown by this@FilesPanel::shown

        override fun packs() = saved.packs()

        override fun switches() = switches.mapValues { scope.config[it.value] }

        override fun switch(key: String, on: Boolean) {
            scope.config[switches[key] ?: throw IOException("No such switch")] = on
        }

        override fun pictures(files: List<String>) = known(files, ::pictureOf)

        override fun lengths(files: List<String>) = known(files, ::lengthOf)

        /** One that cannot be read says nothing about the others. */
        private fun <T : Any> known(files: List<String>, read: (File) -> T?): Map<String, T> = files.mapNotNull { id ->
            try {
                read(saved.file(id))?.let { id to it }
            } catch (_: IOException) {
                null
            }
        }.toMap()

        override fun send(file: String) = scope.caps.newCall(SendMessage, SendMessage.Request(peer, contentOf(saved.file(file)))).enqueue {
            if (it is CapResult.Err) scope.ui.toast(R.string.notice_repeat_failed)
        }

        override fun play(file: String) = play(saved.file(file))

        override fun stop() = this@FilesPanel.stop()

        override fun add(pack: String) {
            scope.post { choose(activity, pack) }
        }

        override fun move(files: List<String>, pack: String) = files.forEach { saved.move(it, pack) }

        override fun remove(files: List<String>) = files.forEach(saved::remove)

        override fun rename(file: String, name: String) = saved.rename(file, name)

        override fun addPack(name: String) = saved.addPack(name)

        override fun renamePack(pack: String, name: String) = saved.renamePack(pack, name)

        override fun removePack(pack: String) = saved.removePack(pack)
    }

    private companion object {
        const val MOST_BYTES = 64L shl 20
    }
}
