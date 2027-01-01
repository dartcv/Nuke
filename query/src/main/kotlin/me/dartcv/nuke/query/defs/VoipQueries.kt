package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The pages and camera hooks of a video call. */
@QueryGroup("voip")
object VoipQueries {
    /** Logged when the user enters a video call page. */
    object LaunchPage : MethodQuery(version = 1, {
        matcher { usingEqStrings("MicroMsg.VoIPMP.Launcher", "launch page ") }
    })

    /** Logged when WeChat starts the camera that a call uses. */
    object StartCamera : MethodQuery(version = 1, {
        matcher { usingEqStrings("MicroMsg.ILinkVoIPCameraHelper", "old startCamera abandon") }
    })

    /** The page of a call, with one person or with a group: WeChat 8.0.81 has no page of its own for group calls any more. */
    object VideoPage : HostClass("com.tencent.mm.plugin.voip.ui.VideoActivity")

    object VideoCreate : HostMethod("com.tencent.mm.plugin.voip.ui.VideoActivity", "void onCreate(android.os.Bundle)")
    object VideoDestroy : HostMethod("com.tencent.mm.plugin.voip.ui.VideoActivity", "void onDestroy()")

    /** Camera 1 gives its preview to a texture; replacing it lets a video play into that texture instead. */
    object CameraPreviewTexture : HostMethod("android.hardware.Camera", "void setPreviewTexture(android.graphics.SurfaceTexture)")

    /** Camera 1 fills its orientation and facing; a video needs them to match its own sides. */
    object CameraInfo : HostMethod("android.hardware.Camera", "static void getCameraInfo(int, android.hardware.Camera\$CameraInfo)")

    /** Camera 2's implementation, hidden from apps, creates the capture session that the preview feeds. */
    object Camera2Device : HostClass("android.hardware.camera2.impl.CameraDeviceImpl")
}
