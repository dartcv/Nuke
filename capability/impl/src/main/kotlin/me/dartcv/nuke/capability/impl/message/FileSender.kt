package me.dartcv.nuke.capability.impl.message

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MessageSendQueries
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Sends files for [SendMessageHandler] the way WeChat sends what somebody shares into it. WeChat stores the message, on a thread of its
 * own for pictures and videos, and uploads the file after that, which may take minutes. So the answer comes when the message is stored.
 */
internal class FileSender(private val hooks: HookService, private val queries: QueryResults) {
    private class Waiting(val ctx: HandlerContext, val reply: Reply<SendMessage.Response>, val to: String, val type: Int)

    private val waiting = ConcurrentLinkedQueue<Waiting>()
    private val voices = VoiceMaker(queries)

    /** Replaced in tests, where Android decodes nothing. */
    internal var sizeOf: (File) -> Int = { file ->
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }.run { maxOf(outWidth, outHeight) }
    }
    internal var makeVoice: (File, HandlerContext) -> Silk = { file, ctx -> voices.make(file) { ctx.isCanceled } }
    internal var onMain = MAIN_THREAD

    fun bootstrap() {
        hooks.after(queries.method(MessageQueries.Insert)) {
            if (waiting.isEmpty() || ((outcome as? Outcome.Returned)?.value as? Long ?: 0) <= 0) return@after
            val message = StoredMessage(checkNotNull(args[0]))
            if (!message.isOwn) return@after
            val answered = waiting.firstOrNull { it.type == message.type && it.to == message.talker } ?: return@after
            if (waiting.remove(answered)) answered.reply.ok(SendMessage.Response(null))
        }
    }

    /**
     * The file that [name] stands for, or null after an answer. Features have files of their own and those that the user chose; everybody
     * else gets only what the user has put into one folder, so that nobody has chats, or the files of this module, sent away.
     */
    fun find(ctx: HandlerContext, name: String, reply: Reply<*>): File? {
        val file = if (ctx.caller is Caller.Feature) File(name) else {
            val shared = folder("send") ?: return null.also { reply.err(ErrorCode.NOT_READY, "The phone's storage is not there", retryable = true) }
            val file = File(shared, name).canonicalFile
            if (file.parentFile != shared.canonicalFile) return null.also { reply.err(ErrorCode.FORBIDDEN, "Only files right in ${shared.path} can be sent") }
            file
        }
        if (file.isFile && file.length() > 0) return file
        reply.err(ErrorCode.NOT_FOUND, "There is no such file, or it is empty")
        return null
    }

    fun sendPicture(ctx: HandlerContext, to: String, file: File, original: Boolean, reply: Reply<SendMessage.Response>) {
        if (sizeOf(file) <= 0) return reply.err(ErrorCode.INVALID_ARGUMENT, "The file is no picture that Android knows")
        val method = queries.method(MessageSendQueries.SendPicture)
        await(ctx, to, StoredMessage.PICTURE, reply) {
            Members.invoke(method, service(method), context(), to, file.path, if (original) 1 else 0, "", "", null)
        }
    }

    fun sendVideo(ctx: HandlerContext, to: String, file: File, reply: Reply<SendMessage.Response>) {
        val method = queries.method(MessageSendQueries.SendVideo)
        await(ctx, to, StoredMessage.VIDEO, reply) {
            // WeChat finds out the length and makes the picture itself.
            Members.invoke(method, service(method), context(), to, file.path, "", 1, 0, false, false, "", "")
        }
    }

    fun sendSticker(ctx: HandlerContext, to: String, file: File, reply: Reply<SendMessage.Response>) {
        if (file.length() > MAX_STICKER) return reply.err(ErrorCode.INVALID_ARGUMENT, "A sticker has at most $MAX_STICKER bytes")
        if (sizeOf(file) <= 0) return reply.err(ErrorCode.INVALID_ARGUMENT, "The file is no picture that Android knows")
        val method = queries.method(MessageSendQueries.SendSticker)
        val service = service(method)
        val name = MessageDigest.getInstance("MD5").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        fun send() = Members.invoke(method, service, context(), to, name) == true
        await(ctx, to, StoredMessage.STICKER, reply) {
            // Adding one that the user has already would take it out of the panel.
            if (!send() && (Members.invoke(queries.method(MessageSendQueries.AddSticker), service, context(), file.path) != name || !send())) {
                throw IOException("WeChat did not take the sticker")
            }
        }
    }

    fun sendVoice(ctx: HandlerContext, to: String, file: File, reply: Reply<SendMessage.Response>) {
        val voice = try {
            makeVoice(file, ctx)
        } catch (e: IOException) {
            return reply.err(ErrorCode.INVALID_ARGUMENT, e.message ?: "The file cannot be read")
        }
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the message was sent")
        val name = Members.invoke(queries.method(MessageSendQueries.NewVoice), null, to, "amr_") as String?
            ?: return reply.hostRejected(0, "WeChat did not take the voice")
        val path = queries.method(MessageSendQueries.VoicePath)
        val key = path.parameterTypes[0].declaredFields.single { it.type == path.parameterTypes[0] && Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }
        val target = Members.invoke(path, service(path), key.get(null), name, true, true) as String
        (Members.invoke(queries.method(MessageSendQueries.Create), null, target) as OutputStream).use { it.write(voice.bytes) }
        if (Members.invoke(queries.method(MessageSendQueries.FinishVoice), null, name, voice.lengthMs, 0, null, null) != true) {
            return reply.hostRejected(0, "WeChat did not take the voice")
        }
        onMain { queries.uploadVoice(name, reply, SendMessage.Response(null)) }
    }

    /** What an app message has as its small picture; null when [file] is none. */
    fun thumbnail(file: File): ByteArray? {
        val size = sizeOf(file).takeIf { it > 0 } ?: return null
        val picture = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = (size / THUMBNAIL).coerceAtLeast(1) }) ?: return null
        val scale = (THUMBNAIL.toFloat() / maxOf(picture.width, picture.height)).coerceAtMost(1f)
        val small = Bitmap.createScaledBitmap(picture, (picture.width * scale).toInt().coerceAtLeast(1), (picture.height * scale).toInt().coerceAtLeast(1), true)
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    /**
     * Where WeChat can send [file] from as a document: it refuses what lies among its own private files. It opens the message's file there
     * later, too, so a copy stays as long as WeChat's servers would have it.
     */
    fun document(file: File, name: String): File {
        if (!file.canonicalPath.startsWith("/data/")) return file
        val folder = folder("sent") ?: throw IOException("The phone's storage is not there")
        val now = System.currentTimeMillis()
        folder.listFiles().orEmpty().filter { now - it.lastModified() > KEEP_MS }.forEach { it.deleteRecursively() }
        return file.copyTo(File(File(folder, now.toString()), name), overwrite = true)
    }

    private fun folder(name: String): File? = context().getExternalFilesDir(null)?.let { File(it, "nuke/$name") }?.apply { mkdirs() }

    private fun context() = Members.invoke(queries.method(MessageQueries.Application), null) as Context

    /** The object of WeChat's that has [method]. It is registered by its one interface of the kind that services have. */
    private fun service(method: Method): Any {
        val find = queries.method(MessageSendQueries.Service)
        val type = method.declaringClass.interfaces.single { find.returnType.isAssignableFrom(it) }
        return checkNotNull(Members.invoke(find, null, type)) { "WeChat has no such service" }
    }

    private fun await(ctx: HandlerContext, to: String, type: Int, reply: Reply<SendMessage.Response>, send: () -> Unit) {
        waiting.removeIf { it.ctx.isCanceled }
        val message = Waiting(ctx, reply, to, type).also(waiting::add)
        try {
            send()
        } catch (e: IOException) {
            if (waiting.remove(message)) reply.hostRejected(0, e.message.orEmpty())
        } catch (t: Throwable) {
            waiting.remove(message)
            throw t
        }
    }

    companion object {
        val QUERIES = mapOf(
            Element.Picture::class to listOf(MessageSendQueries.Service, MessageSendQueries.SendPicture),
            Element.Video::class to listOf(MessageSendQueries.Service, MessageSendQueries.SendVideo),
            Element.Sticker::class to listOf(MessageSendQueries.Service, MessageSendQueries.AddSticker, MessageSendQueries.SendSticker),
            Element.Voice::class to listOf(
                MessageSendQueries.Service, MessageSendQueries.NewVoice, MessageSendQueries.VoicePath, MessageSendQueries.Create,
                MessageSendQueries.FinishVoice, MessageSendQueries.OpenEncoder, MessageSendQueries.Encode, MessageSendQueries.CloseEncoder,
                MessageQueries.NewVoiceUpload,
            ),
            Element.Document::class to listOf(MessageQueries.ParseApp, MessageQueries.SendApp),
            Element.Link::class to listOf(MessageQueries.ParseApp, MessageQueries.SendApp),
        ).mapValues { it.value + MessageQueries.Application + MessageQueries.Insert }

        private const val MAX_STICKER = 10L shl 20
        private const val THUMBNAIL = 150
        private const val KEEP_MS = 14 * 24 * 3_600_000L
    }
}

internal val MAIN_THREAD: (() -> Unit) -> Unit = { Handler(Looper.getMainLooper()).post(it) }

/**
 * Has WeChat send the voice [name], whose message is stored, and answers the [reply], with [done] if it was taken. Main thread: WeChat makes
 * a timer with each upload, which needs a thread with a Looper, and the workers of the capabilities have none.
 */
internal fun <R : Any> QueryResults.uploadVoice(name: String, reply: Reply<R>, done: R) {
    val isTaken = try {
        val upload = constructor(MessageQueries.NewVoiceUpload).apply { isAccessible = true }.newInstance(name, 1)
        Members.invoke(method(MessageQueries.Enqueue), Members.invoke(method(MessageQueries.Queue), null), upload) == true
    } catch (t: Throwable) {
        // Here it would stop WeChat.
        return reply.fail(t)
    }
    if (isTaken) reply.ok(done) else reply.hostRejected(0, "WeChat did not take the voice")
}
