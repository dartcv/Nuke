package me.dartcv.nuke.feature.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** False when Android does not take [text]. */
internal fun Context.copyText(text: String): Boolean {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return try {
        clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
        true
    } catch (_: RuntimeException) {
        // Too long, or not allowed for an app in the background.
        false
    }
}
