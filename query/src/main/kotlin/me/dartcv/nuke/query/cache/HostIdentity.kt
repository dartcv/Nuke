package me.dartcv.nuke.query.cache

import java.security.MessageDigest

/** A file the host loads code from, with the metadata that changes when it is replaced. */
data class CodeFile(val path: String, val device: Long, val inode: Long, val size: Long, val mtime: Long, val ctime: Long)

/**
 * Identifies the code the host runs (docs/06 section 6). A hot patch changes the code but not the version, so the files
 * count too. [files] is null when their metadata cannot be read.
 */
class HostIdentity(versionCode: Long, versionName: String, files: List<CodeFile>?, moduleBuild: String?) {
    /** SHA-256 in hex; null when the code cannot be identified, in which case cached results must not be trusted. */
    val value: String? = if (files.isNullOrEmpty()) null else digest(
        listOf(versionCode.toString(), versionName, moduleBuild.orEmpty()) +
            files.sortedBy { it.path }.flatMap { f ->
                listOf(f.path) + listOf(f.device, f.inode, f.size, f.mtime, f.ctime).map(Long::toString)
            },
    )

    private fun digest(fields: List<String>): String {
        val sha = MessageDigest.getInstance("SHA-256")
        // The length prefix keeps neighbouring fields apart.
        for (field in fields) sha.update("${field.length}:$field".toByteArray(Charsets.UTF_8))
        return sha.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}
