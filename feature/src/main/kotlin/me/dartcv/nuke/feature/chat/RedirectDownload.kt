package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.runtime.hook.opt
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.query.defs.DownloadQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.util.Locale

/**
 * Puts files that arrive as attachments into a folder that the user chooses, instead of WeChat's own attachment folder.
 * The file keeps its original name; when the name is taken, a number comes before it.
 */
@Feature(id = "chat.redirect_download", category = Category.CHAT)
@Requires(queries = [DownloadQueries.ResolveDownloadDirectory::class, DownloadQueries.InitDownloadAttach::class, DownloadQueries.InsertDownloadAttach::class])
object RedirectDownload : FeatureEntry {
    val folder = stringOption(default = "/storage/emulated/0/Download/WeiXin", maxLength = 400)

    override fun FeatureScope.install() {
        before(DownloadQueries.ResolveDownloadDirectory) {
            if (args.opt(0) as? String != "attachment") return@before
            returnEarly(saveDir().absolutePath)
        }
        before(DownloadQueries.InitDownloadAttach) {
            val xml = args.opt(2) as? String ?: return@before
            val current = args.opt(3) as? String
            val redirected = newPath(saveDir(), attachmentName(xml, current), current) ?: return@before
            args[3] = redirected.absolutePath
        }
        before(DownloadQueries.InsertDownloadAttach) {
            val current = args.opt(0) as? String ?: return@before
            if (!looksLikeWechatAttach(current) || isUnder(saveDir(), current)) return@before
            val name = current.replace('\\', '/').substringAfterLast('/').takeIf { it.isNotBlank() } ?: return@before
            newPath(saveDir(), name, null)?.let { args[0] = it.absolutePath }
        }
    }

    private fun FeatureScope.saveDir(): File {
        val option = this@RedirectDownload.folder
        val raw = config[option].trim().ifEmpty { option.default }
        val dir = File(raw)
        if (!dir.exists()) runCatching { dir.mkdirs() }
        return dir
    }

    private fun newPath(dir: File, name: String, currentPath: String?): File? {
        if (dir.exists() && !dir.isDirectory) return null
        runCatching { dir.mkdirs() }
        val safe = name.replace('\u0000', '_').replace('/', '_').replace('\\', '_').trim().ifEmpty { "attachment_${System.currentTimeMillis()}" }
        var candidate = File(dir, safe)
        if (currentPath != null && candidate.absolutePath == currentPath) return candidate
        var index = 1
        while (candidate.exists() && currentPath?.let { sameFile(candidate, it) } != true) {
            candidate = File(dir, "${index++}_$safe")
            if (index > 100) {
                candidate = File(dir, "${System.currentTimeMillis()}_$safe")
                break
            }
        }
        return candidate
    }

    private fun sameFile(file: File, path: String): Boolean = runCatching { file.canonicalPath == File(path).canonicalPath }.getOrDefault(false)

    private fun isUnder(dir: File, path: String): Boolean = runCatching {
        File(path).canonicalPath.startsWith(dir.canonicalPath + File.separator) || File(path).canonicalPath == dir.canonicalPath
    }.getOrDefault(false)
}

/** The name of an attachment from its app message XML, with the extension that the XML names; [fallback] when the XML names none. */
internal fun attachmentName(xml: String, fallback: String?): String {
    val title = xmlTag(xml, "title") ?: xmlTag(xml, "filename") ?: xmlAttr(xml, "title") ?: xmlAttr(xml, "filename")
    val rawBase = title?.replace('\\', '/')?.substringAfterLast('/')?.replace(Regex("[\\u0000-\\u001F]"), "")?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: fallback?.replace('\\', '/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "da_${System.currentTimeMillis()}"
    val extension = (xmlTag(xml, "fileext") ?: xmlAttr(xml, "fileext")).orEmpty().trim().trimStart('.').substringBefore('/').substringBefore('\\')
    if (extension.isEmpty()) return rawBase
    return if (rawBase.lowercase(Locale.ROOT).endsWith(".${extension.lowercase(Locale.ROOT)}")) rawBase else "$rawBase.$extension"
}

private fun xmlTag(xml: String, tag: String): String? = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL)
    .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let(::unescape)

private fun xmlAttr(xml: String, attr: String): String? = Regex("\\b$attr\\s*=\\s*(['\"])(.*?)\\1", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    .find(xml)?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }?.let(::unescape)

private fun unescape(text: String): String = text.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")

private fun looksLikeWechatAttach(path: String): Boolean {
    val normalized = path.replace('\\', '/').lowercase(Locale.ROOT)
    return normalized.startsWith("wcf://attachment/") ||
        (normalized.contains("/micromsg/") && normalized.contains("/attachment/")) ||
        normalized.startsWith("/data/data/com.tencent.mm/") ||
        normalized.startsWith("/data/user/0/com.tencent.mm/")
}
