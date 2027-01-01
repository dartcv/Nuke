package me.dartcv.nuke.feature.media

import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Files that the user has put aside in a feature's folder. All of it waits for the disk. */
internal class SavedFiles(root: File) {
    private val folder = File(root, "saved")

    /** The newest first. */
    fun all(): List<File> = folder.listFiles { file -> file.isFile && !file.name.endsWith(UNFINISHED) }.orEmpty().sortedByDescending(File::lastModified)

    /** Under [name] as far as Android's file system takes it, with a number when there is one like that. What [write] does not finish leaves nothing. */
    fun add(name: String, write: (OutputStream) -> Unit): File {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No folder for it")
        val whole = name.replace(UNSAFE, "_").trim('.', ' ').ifEmpty { "file" }
        val extension = whole.substringAfterLast('.', "").take(8)
        val start = whole.removeSuffix(".$extension").take(60)
        val target = generateSequence(1) { it + 1 }.map { number ->
            File(folder, start + (if (number == 1) "" else " ($number)") + (if (extension.isEmpty()) "" else ".$extension"))
        }.first { !it.exists() }
        val unfinished = File(folder, target.name + UNFINISHED)
        try {
            unfinished.outputStream().use(write)
            if (!unfinished.renameTo(target)) throw IOException("The file cannot be kept")
        } finally {
            unfinished.delete()
        }
        return target
    }

    private companion object {
        const val UNFINISHED = ".part"
        val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    }
}
