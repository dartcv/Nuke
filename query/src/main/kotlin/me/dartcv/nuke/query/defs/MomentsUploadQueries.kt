package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** How WeChat makes the pictures that it uploads to Moments out of those that the user chose. */
@QueryGroup("moments_upload")
object MomentsUploadQueries {
    /** Makes a smaller picture with fewer details: the folder for it, the path of the original and the new name. False when it could not. */
    object MakePicture : MethodQuery(version = 1, {
        matcher {
            named("createPic", "storage.SnsMediaStorage")
            paramTypes("java.lang.String", "java.lang.String", "java.lang.String")
        }
    })

    /** Converts the picture at the first path to WeChat's own format in its full size, and stores it at the second. False when it could not. */
    object Convert : MethodQuery(version = 1, {
        matcher {
            named("convertImg2WxamWithoutZip", "storage.SnsMediaStorage")
            paramTypes("java.lang.String", "java.lang.String")
        }
    })

    /** Whether the picture at a path is in that format. */
    object IsConverted : MethodQuery(version = 1, {
        matcher {
            named("isWxam", "storage.SnsMediaStorage")
            paramTypes("java.lang.String")
        }
    })
}
