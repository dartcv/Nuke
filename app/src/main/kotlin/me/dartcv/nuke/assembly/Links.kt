package me.dartcv.nuke.assembly

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.ui.bridge.BridgeError

private val LINKS = mapOf("source" to "https://github.com/dartcv/Nuke", "channel" to "https://t.me/MikoCIBuilds")

/** Opens one of the project's own pages. The settings page names it, since it must not be able to open just anything. */
internal fun linkEndpoint(open: (url: String) -> Boolean) = "module.link.open" to Endpoint(true, Audience.UI_ONLY, "", "{}") { input ->
    val url = requireNotNull(LINKS[input.required<String>("link")]) { "link must be one of ${LINKS.keys}" }
    if (!open(url)) throw BridgeError("NOT_FOUND", "No app can open links")
    emptyMap()
}

/** False when no app takes it. */
internal fun Context.openLink(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}
