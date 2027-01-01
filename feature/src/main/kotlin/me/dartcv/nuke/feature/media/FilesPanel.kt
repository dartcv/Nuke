package me.dartcv.nuke.feature.media

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.chat.ChatButton
import me.dartcv.nuke.feature.chat.onHold
import me.dartcv.nuke.feature.common.MessageFile
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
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
 * Files of the user's over the lower half of a chat: a tap sends one, holding one removes it. New ones come from Android's page for
 * files, or from the menu of a message. Needs what [onHold], [addToMessageMenu] and [MessageFiles] need, and [SendMessage].
 */
internal abstract class FilesPanel(private val scope: FeatureScope, private val title: Int, private val emptyText: Int, private val columns: Int) {
    /** The kind of files to choose from, such as "audio" with a star behind the slash. */
    abstract val accepts: String
    abstract fun contentOf(file: File): Element

    /** Whether WeChat will take it. Waits for the disk. */
    abstract fun fits(file: File): Boolean

    /** Shows [file] in [old], or in a new view when there is none. */
    abstract fun show(file: File, old: View?, context: Context): View

    private val saved = SavedFiles(scope.folder)
    private val picker = FilePicker(scope.hooks, File(scope.folder, "picked")) { scope.background(it) }
    private var open: Dialog? = null

    fun install(button: ChatButton, messageType: Int, menuTitle: Int) = with(scope) {
        onHold(button, title) { activity, peer -> open(activity, peer) }
        val files = MessageFiles(this)
        addToMessageMenu(menuTitle, "add", fits = { it.type == messageType }) { message ->
            background {
                ui.toast(if (files.of(message)?.use { keep(message, it) } == true) R.string.notice_panel_saved else R.string.notice_save_missing)
            }
        }
        ui.onActivity { _, front -> if (!front) close() }
        onCloseUi(::close)
    }

    private fun keep(message: StoredMessage, file: MessageFile): Boolean = try {
        saved.add(SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date(message.createTime)) + "." + file.type.extension, file::copyTo)
        true
    } catch (_: IOException) {
        false
    }

    private fun close() {
        open?.dismiss()
        open = null
    }

    private fun open(activity: Activity, peer: Peer) = scope.background {
        val files = saved.all()
        scope.post { if (!activity.isFinishing) show(activity, peer, files) }
    }

    private fun show(activity: Activity, peer: Peer, files: List<File>) {
        close()
        val isNight = activity.isNight
        val dialog = Dialog(activity, if (isNight) android.R.style.Theme_DeviceDefault_Dialog_NoActionBar else android.R.style.Theme_DeviceDefault_Light_Dialog_NoActionBar)
        val edge = activity.dp(16f).toInt()
        fun text(id: Int) = TextView(activity).apply {
            text = Strings.get(id)
            textSize = 16f
            setPadding(edge, edge, edge, edge)
        }
        val head = LinearLayout(activity).apply {
            addView(text(title), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(text(R.string.panel_add).apply { setOnClickListener { choose(activity, peer) } })
        }
        val empty = text(emptyText).apply { gravity = Gravity.CENTER }
        val grid = GridView(activity).apply {
            numColumns = columns
            adapter = Files(files)
            emptyView = empty
            setOnItemClickListener { _, _, index, _ -> close().also { send(peer, files[index]) } }
            setOnItemLongClickListener { _, _, index, _ -> true.also { remove(activity, peer, files[index]) } }
        }
        dialog.setContentView(
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(head)
                addView(empty, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            },
        )
        dialog.window?.run {
            setBackgroundDrawable(ColorDrawable(if (isNight) Color.rgb(0x1f, 0x1f, 0x1f) else Color.WHITE))
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, activity.resources.displayMetrics.heightPixels / 2)
        }
        dialog.show()
        open = dialog
    }

    private fun choose(activity: Activity, peer: Peer) {
        close()
        picker.pick(activity, accepts, MOST_BYTES) { result ->
            val picked = result as? FilePicker.Result.Picked
            val isKept = picked != null && try {
                fits(picked.file) && saved.add(picked.name) { out -> picked.file.inputStream().use { it.copyTo(out) } }.exists()
            } catch (_: IOException) {
                false
            }
            if (!isKept && result != FilePicker.Result.Cancelled) scope.ui.toast(R.string.notice_panel_refused)
            open(activity, peer)
        }
    }

    private fun remove(activity: Activity, peer: Peer, file: File) {
        close()
        scope.confirm(Strings.get(R.string.dialog_panel_remove), "") {
            scope.background {
                file.delete()
                open(activity, peer)
            }
        }
    }

    private fun send(peer: Peer, file: File) = scope.caps.newCall(SendMessage, SendMessage.Request(peer, contentOf(file))).enqueue {
        if (it is CapResult.Err) scope.ui.toast(R.string.notice_repeat_failed)
    }

    private inner class Files(private val files: List<File>) : BaseAdapter() {
        override fun getCount() = files.size
        override fun getItem(index: Int) = files[index]
        override fun getItemId(index: Int) = index.toLong()
        override fun getView(index: Int, old: View?, parent: ViewGroup) = show(files[index], old, parent.context)
    }

    private companion object {
        const val MOST_BYTES = 64L shl 20
    }
}
