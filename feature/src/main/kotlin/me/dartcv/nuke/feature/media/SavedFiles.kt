package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FileTray
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.text.Collator

/**
 * Files that the user has put aside in a feature's folder. Those of the first pack lie in it, every other pack is a folder with its name
 * beside them. Ids are paths from there. All of it waits for the disk.
 */
internal class SavedFiles(root: File) {
    private val folder = File(root, "saved")

    /** The first one is always there; the others are in the order of their names. */
    fun packs(): List<FileTray.Pack> {
        val names = folder.listFiles(File::isDirectory).orEmpty().map(File::getName)
        return (listOf(FileTray.FIRST) + names.sortedWith(Collator.getInstance())).map { pack ->
            FileTray.Pack(pack, files(pack).map { FileTray.Item(if (pack == FileTray.FIRST) it.name else "$pack/${it.name}", it.nameWithoutExtension) })
        }
    }

    /** The newest first. */
    private fun files(pack: String): List<File> = folderOf(pack).listFiles { file -> file.isFile && !file.name.endsWith(UNFINISHED) }.orEmpty().sortedByDescending(File::lastModified)

    fun file(id: String): File {
        val path = id.split('/')
        val file = File(folder, id)
        if (path.size > 2 || path.any { it in NO_NAMES } || !file.isFile) throw FileNotFoundException("No such file")
        return file
    }

    private fun folderOf(pack: String): File {
        if (pack == FileTray.FIRST) return folder
        if ('/' in pack || pack in NO_NAMES) throw FileNotFoundException("No such pack")
        return File(folder, pack)
    }

    private fun existing(pack: String) = folderOf(pack).apply { if (pack == FileTray.FIRST) mkdirs() }.also { if (!it.isDirectory) throw FileNotFoundException("No such pack") }

    /** Under [name] as far as Android's file system takes it, with a number when there is one like that. What [write] does not finish leaves nothing. */
    fun add(pack: String, name: String, write: (OutputStream) -> Unit): File {
        val whole = clean(name, "file")
        val target = free(existing(pack), whole.substringBeforeLast('.').take(60), whole.substringAfterLast('.', "").take(8))
        val unfinished = File(target.parentFile, target.name + UNFINISHED)
        try {
            unfinished.outputStream().use(write)
            if (!unfinished.renameTo(target)) throw IOException("The file cannot be kept")
        } finally {
            unfinished.delete()
        }
        return target
    }

    /** Keeps its ending, which says what it is. */
    fun rename(id: String, name: String) {
        val file = file(id)
        val start = clean(name, "file").take(60)
        if (start != file.nameWithoutExtension) file.moveTo(free(checkNotNull(file.parentFile), start, file.extension))
    }

    fun move(id: String, pack: String) {
        val file = file(id)
        val target = existing(pack)
        if (target != file.parentFile) file.moveTo(free(target, file.nameWithoutExtension, file.extension))
    }

    fun remove(id: String) {
        if (!file(id).delete()) throw IOException("The file cannot be removed")
    }

    fun addPack(name: String): String {
        val target = free(folder, clean(name, "pack").take(MAX_PACK), "")
        if (!target.mkdirs()) throw IOException("No folder for it")
        return target.name
    }

    fun renamePack(pack: String, name: String): String {
        val old = named(pack)
        val start = clean(name, "pack").take(MAX_PACK)
        if (start == pack) return pack
        return free(folder, start, "").also { old.moveTo(it) }.name
    }

    fun removePack(pack: String) {
        if (!named(pack).deleteRecursively()) throw IOException("The pack cannot be removed")
    }

    private fun named(pack: String): File = if (pack == FileTray.FIRST) throw FileNotFoundException("The first pack stays") else existing(pack)

    private fun File.moveTo(target: File) {
        if (!renameTo(target)) throw IOException("The file cannot be moved")
    }

    private fun clean(name: String, otherwise: String) = name.replace(UNSAFE, "_").trim('.', ' ').ifEmpty { otherwise }

    private fun free(folder: File, start: String, extension: String): File = generateSequence(1) { it + 1 }.map { number ->
        File(folder, start.trimEnd() + (if (number == 1) "" else " ($number)") + (if (extension.isEmpty()) "" else ".$extension"))
    }.first { !it.exists() }

    private companion object {
        const val UNFINISHED = ".part"
        const val MAX_PACK = 30
        val NO_NAMES = setOf("", ".", "..")
        val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    }
}
