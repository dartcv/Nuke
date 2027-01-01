package me.dartcv.nuke.capability.impl.message

import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.ConcurrentHashMap
import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.contact.ContactReader
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.invalidPeer
import me.dartcv.nuke.capability.impl.isValid
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MessageSendQueries
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService

/**
 * Sends a text with WeChat's own request for it. Making the request stores the message as one to be sent. The request that is at work
 * then, this one or an earlier one, sends all of those; only the message itself tells what became of it. [FileSender] does the files.
 */
@CapabilityHandler(SendMessage::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        MessageQueries.NewText::class, MessageQueries.NewTextId::class, MessageQueries.Queue::class, MessageQueries.Enqueue::class,
        MessageQueries.Update::class, MessageQueries.RequestEnd::class,
    ],
)
@Optional(
    queries = [
        MessageQueries.ParseApp::class, MessageQueries.SendApp::class, MessageQueries.Insert::class, MessageQueries.Application::class,
        MessageQueries.NewVoiceUpload::class, MessageSendQueries.Service::class, MessageSendQueries.SendPicture::class,
        MessageSendQueries.SendVideo::class, MessageSendQueries.AddSticker::class, MessageSendQueries.SendSticker::class,
        MessageSendQueries.NewVoice::class, MessageSendQueries.VoicePath::class, MessageSendQueries.Create::class, MessageSendQueries.FinishVoice::class,
        MessageSendQueries.OpenEncoder::class, MessageSendQueries.Encode::class, MessageSendQueries.CloseEncoder::class,
    ],
)
internal class SendMessageHandler(private val hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<SendMessage.Request, SendMessage.Response>, Bootstrappable {
    private val contacts = ContactReader(hostDatabase(queries))
    private val newText = queries.constructor(MessageQueries.NewText).apply { isAccessible = true }
    private val newTextId = queries.field(MessageQueries.NewTextId)
    private val queue = queries.method(MessageQueries.Queue)
    private val enqueue = queries.method(MessageQueries.Enqueue)
    internal val files = FileSender(hooks, queries)

    private class Sending(val ctx: HandlerContext, val reply: Reply<SendMessage.Response>)

    /** By the id of the message on this phone. */
    private val sending = ConcurrentHashMap<Long, Sending>()

    /** What this thread of WeChat has just marked as failed. It tells why right after that, still on the same thread. */
    private val refused = ThreadLocal<List<Sending>>()

    override fun bootstrap() {
        hooks.before(queries.method(MessageQueries.Update)) {
            // WeChat updates messages all the time, and hardly any of them is waited for.
            val id = args[0] as Long
            if (sending.containsKey(id)) updated(id, StoredMessage(checkNotNull(args[1])))
        }
        hooks.before(queries.method(MessageQueries.RequestEnd)) {
            val failed = refused.get() ?: return@before
            refused.remove()
            val code = args[1] as Int
            for (message in failed) message.reply.hostRejected(code, "WeChat did not send the message")
        }
        if (queries.isAvailable(MessageQueries.Insert)) files.bootstrap()
    }

    private fun updated(id: Long, message: StoredMessage) {
        val status = message.status
        if (status != SENT && status != FAILED) return
        val waiting = sending.remove(id) ?: return
        if (status == FAILED) refused.set(refused.get().orEmpty() + waiting)
        else waiting.reply.ok(SendMessage.Response(message.serverId.takeIf { it != 0L }?.toString()))
    }

    override fun handle(ctx: HandlerContext, request: SendMessage.Request, reply: Reply<SendMessage.Response>) {
        val account = host.uid() ?: return reply.notReady()
        val content = request.content
        val note = request.note
        if (content is Element.Other) return reply.err(ErrorCode.INVALID_ARGUMENT, "Such content can only be received")
        if (note != null && content !is Element.Text) return reply.err(ErrorCode.INVALID_ARGUMENT, "Only a text can have a note")
        if (!request.peer.isValid) return reply.invalidPeer()
        // An id may be made up, or come from a message that wants to mislead whoever read it.
        if (!(contacts.knows(request.peer, account) ?: return reply.notReady())) return reply.err(ErrorCode.NOT_FOUND, "The user has no such friend or group")
        // The caller has given up and may try again.
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the message was sent")
        if (host.uid() != account) return reply.notReady()
        sending.values.removeIf { it.ctx.isCanceled }
        val needs = if (note != null) listOf(MessageQueries.ParseApp, MessageQueries.SendApp) else FileSender.QUERIES[content::class].orEmpty()
        if (!needs.all(queries::isAvailable)) return reply.err(ErrorCode.UNAVAILABLE, "This version of WeChat does not let such a message be sent")
        val to = request.peer.id
        when (content) {
            is Element.Text -> if (note == null) send(to, content.text, Sending(ctx, reply)) else sendApp(to, withNote(content.text, note, account), Sending(ctx, reply))
            is Element.Picture -> files.sendPicture(ctx, to, files.find(ctx, content.file, reply) ?: return, content.original, reply)
            is Element.Video -> files.sendVideo(ctx, to, files.find(ctx, content.file, reply) ?: return, reply)
            is Element.Voice -> files.sendVoice(ctx, to, files.find(ctx, content.file, reply) ?: return, reply)
            is Element.Sticker -> files.sendSticker(ctx, to, files.find(ctx, content.file, reply) ?: return, reply)
            is Element.Document -> {
                val file = files.find(ctx, content.file, reply) ?: return
                val name = (content.name ?: file.name).replace('/', '_')
                sendApp(to, document(name, file), Sending(ctx, reply), files.document(file, name).path)
            }
            is Element.Link -> {
                val picture = content.picture?.let {
                    files.thumbnail(files.find(ctx, it, reply) ?: return) ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "The file is no picture that Android knows")
                }
                sendApp(to, link(content), Sending(ctx, reply), picture = picture)
            }
            is Element.Other -> error("refused above")
        }
    }

    /** Links, files and texts that quote something are app messages. The upload of a [file] takes as long as it takes, so nobody waits for that. */
    private fun sendApp(to: String, xml: String, message: Sending, file: String = "", picture: ByteArray? = null) {
        val app = Members.invoke(queries.method(MessageQueries.ParseApp), null, xml) ?: return message.reply.hostRejected(0, "WeChat did not read its own format")
        val result = checkNotNull(Members.invoke(queries.method(MessageQueries.SendApp), null, app, "", "", to, file, picture))
        val code = Members.fieldOrNull(result, "first") as Int
        // Without an id, another part of WeChat has taken the message, which has yet to store it.
        val id = Members.fieldOrNull(result, "second") as Long?
        if (code != 0 || id != null && id <= 0) return message.reply.hostRejected(code, "WeChat did not store the message")
        // The server has not answered within this call.
        if (file.isEmpty() && id != null) sending[id] = message else message.reply.ok(SendMessage.Response(null))
    }

    private fun send(to: String, text: String, message: Sending) {
        val request = try {
            newText.newInstance(to, text, TEXT, 0, null, null)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
        val id = newTextId.getLong(request)
        if (id <= 0) return message.reply.hostRejected(id.toInt(), "WeChat did not store the message")
        // Early enough even when an earlier request already has the message: the server has to answer first.
        sending[id] = message
        try {
            // False when an earlier request is at work, which is no failure.
            Members.invoke(enqueue, Members.invoke(queue, null), request)
        } catch (t: Throwable) {
            sending.remove(id)
            throw t
        }
    }

    private companion object {
        /** The quote names the user and no message, so nothing opens on a tap and nobody else seems to have written it. */
        fun withNote(text: String, note: String, account: String) =
            app(
                "<title>${text.escaped()}</title><type>57</type><refermsg><type>1</type><svrid>0</svrid>" +
                    "<fromusr>$account</fromusr><chatusr>$account</chatusr><displayname></displayname><content>${note.escaped()}</content></refermsg>",
            )

        fun document(name: String, file: File) = app(
            "<title>${name.escaped()}</title><type>6</type><appattach><totallen>${file.length()}</totallen>" +
                "<fileext>${name.substringAfterLast('.', "").escaped()}</fileext></appattach>",
        )

        fun link(link: Element.Link) =
            app("<title>${link.title.escaped()}</title><des>${link.text.escaped()}</des><type>5</type><url>${link.url.escaped()}</url>")

        /** Without the id of an app, so the message is from none. */
        private fun app(content: String) = "<msg><appmsg appid=\"\" sdkver=\"0\">$content</appmsg></msg>"

        /** XML has no way to write other control characters. */
        fun String.escaped() = filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        const val TEXT = 1

        /** The states of a message that end its sending. When the network fails, it stays as it was, and WeChat tries again later. */
        const val SENT = 2
        const val FAILED = 5
    }
}
