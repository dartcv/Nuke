package me.dartcv.nuke.host.storage

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A text file replaced atomically: write a temporary file, fsync, rename. Updates hold an in-process lock (two channels
 * of one JVM may not lock the same file) and a cross-process FileChannel lock on "<name>.lock".
 */
class AtomicFile(val file: File) {
    fun read(): String? = if (file.isFile) file.readText() else null

    fun update(transform: (String?) -> String): String = processLock().withLock {
        file.absoluteFile.parentFile?.mkdirs()
        RandomAccessFile(File(file.path + LOCK_SUFFIX), "rw").use { lockFile ->
            val lock = lockFile.channel.lock()
            try {
                val next = transform(read())
                val temp = File(file.path + TEMP_SUFFIX)
                FileOutputStream(temp).use { out ->
                    out.write(next.toByteArray(Charsets.UTF_8))
                    out.fd.sync()
                }
                if (!temp.renameTo(file)) throw IOException("Cannot rename $temp to $file")
                next
            } finally {
                lock.release()
            }
        }
    }

    private fun processLock(): ReentrantLock = LOCKS.computeIfAbsent(file.absoluteFile.normalize().path) { ReentrantLock() }

    private companion object {
        const val LOCK_SUFFIX = ".lock"
        const val TEMP_SUFFIX = ".tmp"
        val LOCKS = ConcurrentHashMap<String, ReentrantLock>()
    }
}
