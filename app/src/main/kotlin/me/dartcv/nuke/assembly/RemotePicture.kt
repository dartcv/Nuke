package me.dartcv.nuke.assembly

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import me.dartcv.nuke.runtime.log.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Avatars for the settings page, which has no network and no files: they go there as data URLs. They come from WeChat's own
 * servers, as WeChat itself loads them. Never an address in the log: it names the picture.
 */
internal object RemotePicture {
    private const val QUALITY = 90
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val TIMEOUT_MS = 5_000

    /** The picture at [url], no smaller than [side] pixels if it has as many; null when there is none. Blocks. */
    fun load(url: String, side: Int): String? = download(url)?.let { dataUrl(it, side) }

    private fun download(url: String): ByteArray? {
        var connection: HttpURLConnection? = null
        return try {
            // Null for an address of another kind, such as that of a file.
            connection = URL(url).openConnection() as? HttpURLConnection ?: return null
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode == HttpURLConnection.HTTP_OK) connection.inputStream.use(::readLimited) else null
        } catch (_: IOException) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** Null when there is more than an avatar has. */
    private fun readLimited(input: InputStream): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > MAX_BYTES) return null
            output.write(buffer, 0, count)
        }
    }

    /** Null when Android cannot read the image. */
    private fun dataUrl(data: ByteArray, side: Int): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / side) }
        val image = BitmapFactory.decodeByteArray(data, 0, data.size, options)
            ?: return null.also { Log.w("avatar_unreadable type=${bounds.outMimeType}") }
        val (format, type) = if (image.hasAlpha()) Bitmap.CompressFormat.PNG to "png" else Bitmap.CompressFormat.JPEG to "jpeg"
        val bytes = ByteArrayOutputStream().also { image.compress(format, QUALITY, it) }.toByteArray()
        return "data:image/$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
