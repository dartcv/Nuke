package me.dartcv.nuke.feature.calls

import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.hardware.camera2.params.OutputConfiguration
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.view.Surface
import java.io.File
import java.lang.reflect.Modifier
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.VoipQueries
import me.dartcv.nuke.runtime.hook.opt
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Plays a video file instead of what the camera sees during a video call. The camera receives a tiny dummy picture, so
 * WeChat keeps its call open; the chosen video goes to the surface that would have shown the camera. Without a chosen
 * file nothing changes.
 */
@Feature(id = "calls.virtual_video", category = Category.CALLS)
@Requires(queries = [VoipQueries.CameraPreviewTexture::class, VoipQueries.CameraInfo::class, VoipQueries.StartCamera::class, VoipQueries.LaunchPage::class])
@Optional(
    queries = [
        VoipQueries.VideoCreate::class, VoipQueries.VideoDestroy::class, VoipQueries.Camera2Device::class,
    ],
)
object VirtualVideo : FeatureEntry {
    val video = fileOption(accept = "video/*", maxBytes = 512 shl 20)

    override fun FeatureScope.install() {
        val lock = Any()
        var active = false
        var player: MediaPlayer? = null
        var ownedSurface: Surface? = null
        var dummyTexture: SurfaceTexture? = null
        var dummySurface: Surface? = null

        fun file(): File? = config[video]?.takeIf { it.isFile && it.length() > 0 }
        fun dummy(): Surface {
            val texture = dummyTexture ?: SurfaceTexture(10).apply { setDefaultBufferSize(1, 1) }.also { dummyTexture = it }
            return dummySurface?.takeIf { it.isValid } ?: Surface(texture).also { dummySurface = it }
        }
        fun release() {
            synchronized(lock) {
                player?.let { runCatching { it.release() } }
                player = null
                ownedSurface?.let { runCatching { it.release() } }
                ownedSurface = null
            }
        }
        fun start(surface: Surface, owns: Boolean) {
            val chosen = file() ?: return
            if (!surface.isValid) return
            synchronized(lock) {
                release()
                val next = MediaPlayer()
                player = next
                ownedSurface = if (owns) surface else null
                runCatching {
                    next.setDataSource(chosen.absolutePath)
                    next.setSurface(surface)
                    next.isLooping = true
                    next.setVolume(0f, 0f)
                    next.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                    next.setOnPreparedListener { prepared -> if (player === prepared) runCatching { prepared.start() } }
                    next.setOnErrorListener { failed, _, _ -> if (player === failed) release(); true }
                    next.prepareAsync()
                }.onFailure { release() }
            }
        }
        fun shouldReplace() = active && file() != null
        fun portrait(chosen: File): Boolean {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(chosen.absolutePath)
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val realWidth = if (rotation == 90 || rotation == 270) height else width
                val realHeight = if (rotation == 90 || rotation == 270) width else height
                realWidth < realHeight
            } catch (_: Throwable) {
                false
            } finally {
                runCatching { retriever.release() }
            }
        }

        before(VoipQueries.StartCamera) { active = true }
        before(VoipQueries.LaunchPage) { active = true }
        if (isAvailable(VoipQueries.VideoCreate)) before(VoipQueries.VideoCreate) { active = true }
        if (isAvailable(VoipQueries.VideoDestroy)) before(VoipQueries.VideoDestroy) { active = false; release() }

        before(VoipQueries.CameraPreviewTexture) {
            if (!shouldReplace()) return@before
            val target = args.opt(0) as? SurfaceTexture ?: return@before
            args[0] = dummyTexture ?: SurfaceTexture(10).apply { setDefaultBufferSize(1, 1) }.also { dummyTexture = it }
            start(Surface(target), owns = true)
        }
        after(VoipQueries.CameraInfo) {
            if (!shouldReplace()) return@after
            val info = args.opt(1) as? Camera.CameraInfo ?: return@after
            val chosen = file() ?: return@after
            val front = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
            info.orientation = if (portrait(chosen)) (if (front) 90 else 270) else 0
            info.facing = Camera.CameraInfo.CAMERA_FACING_BACK
        }

        if (isAvailable(VoipQueries.Camera2Device)) {
            val device = queries.clazz(VoipQueries.Camera2Device)
            for (name in listOf("createCaptureSession", "createCaptureSessionByOutputConfigurations", "createExtensionSession")) {
                for (method in device.declaredMethods.filter { it.name == name && !Modifier.isStatic(it.modifiers) }) {
                    before(method) {
                        if (!shouldReplace()) return@before
                        val index = args.size
                        for (i in 0 until index) {
                            val arg = args.opt(i) ?: continue
                            if (arg !is List<*>) continue
                            if (arg.isNotEmpty() && arg.all { it is Surface }) {
                                val original = arg.filterIsInstance<Surface>()
                                val first = original.firstOrNull() ?: continue
                                args[i] = List(arg.size) { dummy() }
                                start(first, owns = false)
                                break
                            }
                            if (arg.isNotEmpty() && arg.all { it is OutputConfiguration }) {
                                val original = arg.filterIsInstance<OutputConfiguration>().mapNotNull { runCatching { it.surface }.getOrNull() }
                                val first = original.firstOrNull() ?: continue
                                args[i] = original.map { OutputConfiguration(dummy()) }
                                start(first, owns = false)
                                break
                            }
                        }
                    }
                }
            }
        }
        onCloseUi { active = false; release(); dummySurface?.let { runCatching { it.release() } }; dummyTexture?.let { runCatching { it.release() } } }
    }

}
