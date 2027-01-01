package me.dartcv.nuke.query.defs

import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The picture of a person or a group, as almost all of WeChat draws it. */
@QueryGroup("avatar")
object AvatarQueries {
    /** Draws it. The object has the id and, as its only number, the radius of the corners as a part of the side. Anchored on the tag of its log. */
    object Draw : MethodQuery(version = 1, {
        matcher {
            name = "draw"
            paramTypes("android.graphics.Canvas")
            usingStrings("MicroMsg.AvatarRoundDrawable")
        }
    })

    /** Puts the picture, which has its corners by now, on the canvas. */
    @DependsOn(Draw::class)
    object Put : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Draw)
            returnType = "void"
            paramTypes("android.graphics.Canvas", "android.graphics.Bitmap")
        }
    })

    /** Writes a picture, in a format and with a quality, to a path. Anchored on what it throws without one. */
    object Save : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramTypes("android.graphics.Bitmap", "int", "android.graphics.Bitmap\$CompressFormat", "java.lang.String", "boolean")
            usingStrings("saveBitmapToImage pathName null or nil")
        }
    })

    /** Where the user cuts a picture to a square, for an avatar and for other things. */
    object CropPage : HostClass("com.tencent.mm.plugin.gallery.picker.view.ImageCropUI")
}
