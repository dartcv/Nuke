package me.dartcv.nuke.feature.common

import android.content.Context
import android.content.Intent
import java.io.File

// WeChat's own editor for a new post of Moments, filled with something. The user still decides who sees it, and publishes it. WeChat
// copies the files then, so they have to stay until the editor is closed.

/** With up to nine [pictures], or without any for a post that is only a text. */
internal fun Context.editPost(text: String, pictures: List<File>) = openEditor(if (pictures.isEmpty()) TEXT else PICTURES, text) {
    if (pictures.isNotEmpty()) putStringArrayListExtra("sns_kemdia_path_list", pictures.mapTo(ArrayList()) { it.path })
}

/** With a video, whose MD5 is [hash], and the picture that stands for it. */
internal fun Context.editVideoPost(text: String, video: File, hash: String, cover: File) = openEditor(VIDEO, text) {
    putExtra("KSightPath", video.path)
    putExtra("KSightThumbPath", cover.path)
    putExtra("sight_md5", hash)
}

/** With a link, whose card shows [title] and [cover]. */
internal fun Context.editLinkPost(text: String, url: String, title: String, cover: File?) = openEditor(LINK, text) {
    putExtra("Ksnsupload_link", url)
    putExtra("Ksnsupload_title", title)
    if (cover != null) putExtra("KsnsUpload_imgPath", cover.path)
}

private const val PICTURES = 0
private const val LINK = 1
private const val TEXT = 9
private const val VIDEO = 14

private fun Context.openEditor(kind: Int, text: String, fill: Intent.() -> Unit) = startActivity(
    Intent().setClassName(packageName, "com.tencent.mm.plugin.sns.ui.SnsUploadUI")
        .putExtra("Ksnsupload_type", kind).putExtra("Kdescription", text).putExtra("KSnsPostManu", true).apply(fill),
)
