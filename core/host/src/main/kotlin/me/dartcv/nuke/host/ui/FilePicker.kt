package me.dartcv.nuke.host.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import me.dartcv.nuke.runtime.hook.HookService
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lets the user choose a file on the screen that Android has for that. Its copy goes into [folder], which holds the last one
 * only. The answer goes to the Activity that asked. In one of WeChat's, [hooks] takes it from there before WeChat sees it; one of
 * the module's own has no hooks and hands it to [take].
 */
class FilePicker(private val hooks: HookService?, private val folder: File, private val background: (() -> Unit) -> Unit) {
    sealed interface Result {
        /** [name] is the user's. */
        class Picked(val file: File, val name: String) : Result
        data object Cancelled : Result
        class Failed(val reason: String) : Result
    }

    private class Request(val maxBytes: Long, val each: (Result) -> Unit, val done: () -> Unit)

    private val code = FIRST_CODE + COUNT.getAndIncrement() % 256

    // Main thread.
    private val watched = HashSet<Method>()
    private var request: Request? = null

    /** Main thread. [type] is such as "audio" with a star behind the slash; [done] runs on a background thread. A new call takes the place of one without an answer. */
    fun pick(activity: Activity, type: String, maxBytes: Long, done: (Result) -> Unit) = ask(activity, type, isMany = false, Request(maxBytes, done) {})

    /** The same for any number of files. [each] gets one after the other, and its copy only lasts that long; [done] follows the last. */
    fun pickMany(activity: Activity, type: String, maxBytes: Long, each: (Result) -> Unit, done: () -> Unit) = ask(activity, type, isMany = true, Request(maxBytes, each, done))

    private fun ask(activity: Activity, type: String, isMany: Boolean, asked: Request) {
        if (hooks != null) {
            val answer = answerOf(activity.javaClass)
            if (watched.add(answer)) hooks.before(answer) { if (take(args[0], args[1], args[2], receiver as Activity)) returnEarly(null) }
        }
        request = asked
        try {
            val page = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                this.type = type
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, isMany)
            }
            activity.startActivityForResult(page, code)
        } catch (_: ActivityNotFoundException) {
            request = null
            background { answer(asked, listOf { Result.Failed("Android has no file picker") }) }
        }
    }

    /** Main thread. What onActivityResult got; false when it was not the answer to a question from here. */
    fun take(code: Any?, result: Any?, data: Any?, activity: Activity): Boolean {
        val asked = request?.takeIf { code == this.code } ?: return false
        request = null
        val chosen = if (result == Activity.RESULT_OK) chosen(data as? Intent) else emptyList()
        val resolver = activity.contentResolver
        background { answer(asked, chosen.map { { copy(resolver, it, asked.maxBytes) } }.ifEmpty { listOf { Result.Cancelled } }) }
        return true
    }

    /** Several come as a clip, a single one may come either way. */
    private fun chosen(data: Intent?): List<Uri> =
        data?.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } } ?: listOfNotNull(data?.data)

    private fun answer(asked: Request, results: List<() -> Result>) {
        for (result in results) asked.each(result())
        asked.done()
    }

    private fun copy(resolver: ContentResolver, from: Uri, maxBytes: Long): Result = try {
        val name = resolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val content = resolver.openInputStream(from) ?: throw IOException("The file cannot be read")
        val copy = content.use { keep(it, name, maxBytes) }
        Result.Picked(copy, name ?: copy.name)
    } catch (e: IOException) {
        Result.Failed(e.message ?: e.javaClass.simpleName)
    } catch (e: RuntimeException) {
        // What the app with the file throws comes through as it is.
        Result.Failed(e.javaClass.simpleName)
    }

    internal fun keep(content: InputStream, name: String?, maxBytes: Long): File {
        folder.mkdirs()
        folder.listFiles()?.forEach(File::delete)
        val extension = name.orEmpty().substringAfterLast('.', "").filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.take(8)
        val copy = File(folder, if (extension.isEmpty()) "picked" else "picked.$extension")
        copy.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val count = content.read(buffer)
                if (count < 0) break
                size += count
                if (size > maxBytes) throw IOException("Larger than ${maxBytes shr 10} KiB")
                out.write(buffer, 0, count)
            }
        }
        return copy
    }

    internal companion object {
        /** Activities of androidx take no more than 16 bits. */
        private const val FIRST_CODE = 0x4e00
        private val COUNT = AtomicInteger()

        /** The method that hears the answer first in an Activity of [type]. */
        fun answerOf(type: Class<*>): Method = generateSequence(type) { it.superclass }.firstNotNullOf { owner ->
            owner.declaredMethods.firstOrNull {
                it.name == "onActivityResult" && !it.isSynthetic &&
                    it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java))
            }
        }
    }
}
