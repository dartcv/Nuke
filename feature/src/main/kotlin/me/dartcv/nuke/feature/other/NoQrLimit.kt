package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The server refuses some codes that were read from a picture. WeChat tells it that the camera has read them. */
@Feature(id = "other.no_qr_limit", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.ReadCode::class])
object NoQrLimit : FeatureEntry {
    private const val SOURCE = 3
    private const val SCENE = 4
    private const val CAMERA_SOURCE = 0
    private const val CAMERA_SCENE = 4

    /** A picture from the album, and one that was held down: in a chat, in Moments, on a web page and elsewhere. */
    private val PICTURES = setOf(34, 30, 37, 38, 40)

    override fun FeatureScope.install() {
        before(SystemQueries.ReadCode) {
            if (args[SCENE] !in PICTURES) return@before
            args[SOURCE] = CAMERA_SOURCE
            args[SCENE] = CAMERA_SCENE
        }
    }
}
