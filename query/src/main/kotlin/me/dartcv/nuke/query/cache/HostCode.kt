package me.dartcv.nuke.query.cache

import android.content.pm.ApplicationInfo
import android.system.Os
import dalvik.system.BaseDexClassLoader
import dalvik.system.DexFile

/** Finds the files the host's code comes from, for HostIdentity. */
object HostCode {
    /** Null when a file cannot be identified, for example code that a hot patch loaded from memory. */
    fun read(app: ApplicationInfo, loader: ClassLoader): List<CodeFile>? =
        files(listOf(app.sourceDir) + app.splitSourceDirs.orEmpty(), { dexPaths(loader) }, ::stat)

    internal fun files(apks: List<String>, dexPaths: () -> List<String?>, stat: (String) -> CodeFile): List<CodeFile>? = try {
        val paths = apks + dexPaths().map { it ?: throw IllegalStateException("Code without a file") }
        paths.distinct().map(stat)
    } catch (_: Exception) {
        null
    }

    private fun stat(path: String): CodeFile =
        Os.stat(path).let { CodeFile(path, it.st_dev, it.st_ino, it.st_size, it.st_mtime, it.st_ctime) }

    /** What the class loader really reads, which includes hot patches. */
    @Suppress("DEPRECATION") // Nothing else tells which files the code comes from.
    private fun dexPaths(loader: ClassLoader): List<String?> {
        val pathList = checkNotNull(field(BaseDexClassLoader::class.java, "pathList").get(loader))
        val elements = field(pathList.javaClass, "dexElements").get(pathList) as Array<*>
        // Elements that only hold resources have no dex file.
        return elements.filterNotNull().mapNotNull { field(it.javaClass, "dexFile").get(it) as DexFile? }
            .map { dex -> dex.name?.takeIf { it.startsWith("/") } }
    }

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
}
