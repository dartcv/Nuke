package me.dartcv.nuke.feature.common

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.OutputStream

private const val MAX_BYTES = 512L shl 20

/**
 * Saves media from the web like [saveFile] and tells where it went. [urls] lead to the same thing; the first that answers is taken. [name] has no
 * extension: that comes from what the file is. Throws when no app could open it. Waits for the network and the disk. [store] is for tests.
 */
@Throws(IOException::class)
internal fun Context.saveFromWeb(
    urls: List<String>, name: String, isAudio: Boolean = false, store: (String, String, (OutputStream) -> Unit) -> String = this::saveFile,
): String {
    val loaded = File.createTempFile("nuke", ".media", cacheDir)
    try {
        downloadFirst(urls, loaded)
        val type = mediaTypeOf(loaded, isAudio) ?: throw IOException("The format is unknown")
        return store("$name.${type.extension}", type.mime) { out -> loaded.inputStream().use { it.copyTo(out) } }
    } finally {
        loaded.delete()
    }
}

private fun downloadFirst(urls: List<String>, target: File) {
    var failure: IOException? = null
    for (url in urls) {
        try {
            return download(url, target, MAX_BYTES)
        } catch (e: IOException) {
            failure = e
        }
    }
    throw failure ?: IOException("There is no address")
}
