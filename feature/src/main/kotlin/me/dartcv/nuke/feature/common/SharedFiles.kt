package me.dartcv.nuke.feature.common

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Puts what [write] gives into Downloads/Nuke, or before Android 10 into the app's own documents, where other apps see it,
 * and tells where it went. Waits for the disk.
 */
@Throws(IOException::class)
fun Context.saveFile(name: String, mime: String, write: (OutputStream) -> Unit): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        val folder = File(getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: throw IOException("No shared storage"), "Nuke")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot create $folder")
        val file = File(folder, name)
        try {
            file.outputStream().use(write)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return file.path
    }
    val place = "${Environment.DIRECTORY_DOWNLOADS}/Nuke"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, place)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("No room in $place")
    try {
        (contentResolver.openOutputStream(uri) ?: throw IOException("Cannot write to $place")).use(write)
        contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        contentResolver.delete(uri, null, null)
        throw e
    }
    return "$place/$name"
}
