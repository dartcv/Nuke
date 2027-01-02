package me.dartcv.nuke.query.defs

import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/**
 * The picture of a person or a group. WeChat has two drawables for it: on Android 9 and later [DrawLoaded] shows friends and
 * groups nearly everywhere, and [Draw] what is left, such as ids of other kinds and views that crop their picture.
 */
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

    /**
     * Draws the one that loads its picture by itself: it starts a loader that reads the radius after the call has returned.
     * Anchored on the prefix of the files that it looks for.
     */
    object DrawLoaded : MethodQuery(version = 1, {
        matcher {
            name = "draw"
            paramTypes("android.graphics.Canvas")
            declaredClass { superClass("android.graphics.drawable.BitmapDrawable") }
            usingStrings("small_")
        }
    })

    /** Whom that one shows. It has the group where the person was met too, but only hands that to its loader. */
    @DependsOn(DrawLoaded::class)
    object LoadedId : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(DrawLoaded)
            type = "java.lang.String"
            addReadMethod { descriptor = context.descriptor(DrawLoaded) }
        }
    })

    /**
     * Gives an ImageView the picture of the person or group with an id. The number is the radius of the corners as a part of the
     * side. Anchored on what it logs without a view; the one that others call with a view and an id alone logs that too.
     */
    object Show : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("android.widget.ImageView", "java.lang.String", "float", "boolean")
            usingEqStrings("MicroMsg.AvatarDrawable", "imageView is null")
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
