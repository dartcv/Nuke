package me.dartcv.nuke.feature.other

import android.content.Context
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Stage
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

/**
 * Deletes what WeChat can make again: the folders that Android calls caches, logs and crash reports. Chats, pictures, mini
 * programs and their data stay.
 */
@Feature(id = "other.clean_cache", category = Category.OTHER, stage = Stage.DEFERRED, hotToggle = true)
object CleanCache : FeatureEntry {
    val now = actionOption()
    val daily = boolOption(default = false)

    private const val DAY = 24 * 60 * 60 * 1000L
    private const val CHECK_EVERY = DAY / 24

    override fun FeatureScope.install() {
        // Says when it was cleaned last.
        val mark = File(folder, "cleaned")

        fun clean(context: Context, done: (freed: String) -> Unit) = background {
            val freed = foldersOf(context).sumOf { deleteOld(it, System.currentTimeMillis() - DAY) }
            mark.writeText("")
            mark.setLastModified(System.currentTimeMillis())
            done(String.format(Locale.ROOT, "%.1f MB", freed / 1e6))
        }

        fun check() {
            val context = ui.activity?.applicationContext
            if (context != null && config[daily] && System.currentTimeMillis() - mark.lastModified() >= DAY) {
                clean(context) { RecordBook(folder).add(Strings.get(R.string.feature_other_clean_cache_freed, it), RecordBook.Outcome.DONE) }
            }
            post(CHECK_EVERY, ::check)
        }

        onTap(now) {
            val context = ui.activity?.applicationContext ?: return@onTap
            clean(context) { ui.toast(R.string.feature_other_clean_cache_freed, it) }
        }
        post(action = ::check)
    }

    private fun foldersOf(context: Context): List<File> {
        val inner = context.filesDir.parentFile
        val outer = context.externalCacheDir?.parentFile
        return listOfNotNull(context.cacheDir, context.externalCacheDir, File(context.filesDir, "xlog"), File(context.filesDir, "crash")) +
            listOfNotNull(inner, outer).flatMap { listOf(File(it, "MicroMsg/xlog"), File(it, "MicroMsg/crash")) }
    }

    /**
     * Deletes the files below [folder] that nobody changed since [before], so that nothing in use goes away, and returns their
     * size. Does not follow links. Folders stay, as WeChat may have looked already whether they exist.
     */
    internal fun deleteOld(folder: File, before: Long): Long {
        if (!folder.isDirectory) return 0
        var freed = 0L
        Files.walkFileTree(folder.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                if (attributes.isRegularFile && attributes.lastModifiedTime().toMillis() < before && file.toFile().delete()) freed += attributes.size()
                return FileVisitResult.CONTINUE
            }

            // Others work in these folders too; what cannot be read or is gone meanwhile stays out of it.
            override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.CONTINUE

            override fun postVisitDirectory(folder: Path, e: IOException?) = FileVisitResult.CONTINUE
        })
        return freed
    }
}
