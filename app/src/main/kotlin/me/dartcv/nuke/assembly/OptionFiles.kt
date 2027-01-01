package me.dartcv.nuke.assembly

import java.io.File
import java.io.IOException

/**
 * The files that the user chose for options. [folder] has one folder per feature, and in there each file has one of its own, "<key>-<number>", so that it
 * can keep the user's name for it and a new one never has the path of the one before.
 */
internal class OptionFiles(private val folder: File, private val now: () -> Long = System::currentTimeMillis) {
    /** Moves [file] to the option [key] of the feature [id] and returns its place there, which is what the configuration keeps. */
    fun take(id: String, key: String, file: File, name: String): String {
        val place = "$key-${now()}/${fit(name)}"
        val target = File(File(folder, id), place)
        target.parentFile!!.mkdirs()
        if (!file.renameTo(target)) throw IOException("The file cannot be kept")
        return place
    }

    /** Deletes the files of the option but the one at [place]. */
    fun clean(id: String, key: String, place: String = "") {
        val kept = place.substringBefore('/')
        File(folder, id).listFiles { file -> file.name.startsWith("$key-") && file.name != kept }?.forEach { it.deleteRecursively() }
    }

    /** The end of a long name has what tells the kind of the file. File systems take no more than 255 bytes. */
    private fun fit(name: String): String =
        name.map { if (it == '/' || it.isISOControl()) '_' else it }.joinToString("").takeLast(MAX_NAME).takeIf { it.any { c -> c != '.' } } ?: "file"

    private companion object {
        const val MAX_NAME = 60
    }
}
