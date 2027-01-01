package me.dartcv.nuke.feature.message

import android.content.Context
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumOption
import me.dartcv.nuke.feature.common.MessageFiles
import me.dartcv.nuke.feature.common.namesIn
import me.dartcv.nuke.feature.common.saveFile
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Writes a conversation as this phone has it into a zip in the downloads: its messages as one file, and the pictures and files next to it. */
@Feature(id = "message.export", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageQueries.ByServerId::class,
        MessageFileQueries.Open::class, MessageFileQueries.Key::class, MessageFileQueries.Path::class,
        MessageFileQueries.PicturePath::class, MessageFileQueries.Pictures::class,
        MessageFileQueries.Sticker::class, MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class,
        MessageFileQueries.ToGif::class, MessageFileQueries.ToPicture::class,
    ],
    capabilities = [ListMessages::class, ListFriends::class, ListGroups::class, ListGroupMembers::class],
)
object Export : FeatureEntry {
    enum class Format(internal val open: (Appendable) -> MessageWriter) { TEXT(::TextWriter), JSON(::JsonWriter) }

    val format = enumOption(Format.TEXT)
    val media = boolOption(default = true)
    val start = actionOption()

    private const val PAGE = 200
    private const val PROGRESS_MS = 10_000L

    override fun FeatureScope.install() = installWith { name, write -> saveFile(name, "application/zip", write) }

    /** For tests, which have no storage. */
    internal fun FeatureScope.installWith(save: Context.(String, (OutputStream) -> Unit) -> String) {
        val isBusy = AtomicBoolean()
        onTap(start) {
            val context = ui.activity?.applicationContext ?: return@onTap
            ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.feature_message_export_title),
                    text = Strings.get(R.string.feature_message_export_question),
                    peers = PeerChoice(),
                    buttons = listOf(
                        DialogButton(Strings.get(R.string.web_cancel)),
                        DialogButton(Strings.get(R.string.feature_message_export_start), isMain = true) {
                            val peer = Conversations.peerOf(peers.single())
                            if (peer == null || !isBusy.compareAndSet(false, true)) return@DialogButton ui.toast(R.string.feature_message_export_busy)
                            ui.toast(R.string.feature_message_export_started)
                            background {
                                try {
                                    export(peer) { name, write -> context.save(name, write) }
                                } finally {
                                    isBusy.set(false)
                                }
                            }
                        },
                    ),
                )
            }
        }
    }

    private fun FeatureScope.export(peer: Peer, save: (String, (OutputStream) -> Unit) -> String) {
        // The messages are only complete when all files are in the zip, which takes one entry after the other.
        val messages = File(folder, "messages.part")
        val spare = File(folder, "file.part")
        try {
            val names = namesIn(peer)
            val title = (names[peer.id] ?: peer.id).replace(UNSAFE, "_").take(60)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
            var count = 0
            val place = save("${title}_$stamp.zip") { out ->
                val zip = ZipOutputStream(out)
                count = messages.bufferedWriter().use { write(peer, names, zip, spare, config[format].open(it)) }
                zip.putNextEntry(ZipEntry(if (config[format] == Format.JSON) "messages.json" else "messages.txt"))
                messages.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                zip.finish()
            }
            ui.toast(R.string.feature_message_export_done, count, place)
        } catch (_: IOException) {
            ui.toast(R.string.feature_message_export_failed)
        } finally {
            messages.delete()
            spare.delete()
        }
    }

    /** Puts the files of the messages into [zip] and the messages themselves into [writer], and gives their number. */
    private fun FeatureScope.write(peer: Peer, names: Map<String, String>, zip: ZipOutputStream, spare: File, writer: MessageWriter): Int {
        val files = MessageFiles(this)
        var count = 0
        var told = System.currentTimeMillis()
        while (true) {
            val page = when (val result = caps.newCall(ListMessages, ListMessages.Request(peer, count, PAGE, oldestFirst = true)).execute()) {
                is CapResult.Ok -> result.value.messages
                is CapResult.Err -> throw IOException("The messages cannot be read: ${result.error.code}")
            }
            for (message in page) {
                count++
                val stored = if (message.content is Element.Other) stored(peer, message) else null
                val file = if (stored != null && config[media]) files.copy(stored, count, zip, spare) else null
                writer.add(message, message.senderUid?.let { names[it] ?: it }, stored?.let(::aboutOf), file)
            }
            if (page.size < PAGE) break
            if (System.currentTimeMillis() - told > PROGRESS_MS) {
                told = System.currentTimeMillis()
                ui.toast(R.string.feature_message_export_progress, count)
            }
        }
        writer.end()
        return count
    }

    private fun FeatureScope.stored(peer: Peer, message: ListMessages.Message): StoredMessage? {
        val id = message.msgId?.toLongOrNull() ?: return null
        return Members.invoke(queries.method(MessageQueries.ByServerId), null, peer.id, id)?.let(::StoredMessage)?.takeIf { it.talker == peer.id }
    }

    /** The name of the file's entry; null when WeChat does not have the file, or not all of it, which only shows after copying. */
    private fun MessageFiles.copy(message: StoredMessage, number: Int, zip: ZipOutputStream, spare: File): String? = of(message)?.use { file ->
        try {
            spare.outputStream().use(file::copyTo)
        } catch (_: IOException) {
            return null
        }
        val name = "media/$number" + if (file.name.isEmpty()) ".${file.type.extension}" else "_${file.name.replace(UNSAFE, "_")}"
        zip.putNextEntry(ZipEntry(name))
        spare.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
        name
    }

    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
}
