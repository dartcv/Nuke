package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** Where WeChat has the pictures and videos of posts. A medium is an entry of the list in a post's content; paths are of its own file system. */
@QueryGroup("moments_file")
object MomentsFileQueries {
    /** Gives what loads pictures. */
    object Loader : MethodQuery(version = 1, { matcher { named("getImageLoader", "model.SnsCore") } })

    /** The path of the best file that is there for a picture, or the one where it would be. */
    object PicturePath : MethodQuery(version = 1, { matcher { named("getExistSnsDirectPath", "model.LazyerImageLoader2") } })

    /** Has a picture loaded: a size, the medium, from where it comes and the post's id. */
    object LoadPicture : MethodQuery(version = 1, {
        matcher {
            named("pushToImageLoaderUi", "model.LazyerImageLoader2")
            paramCount = 4
        }
    })

    /** The path of a video that is loaded to its end, or nothing: the post's id as WeChat's tables have it, and the medium. */
    object VideoPath : MethodQuery(version = 1, { matcher { named("isDownloadFinish", "model.SnsVideoLogic") } })

    /** Has a video loaded that is not there: the post, the medium, from where it comes, whether to start now, and an id for statistics. */
    object LoadVideo : MethodQuery(version = 1, { matcher { named("pushSightLoader", "model.LazyerImageLoader2") } })

    /** The path of the picture that stands for a video. */
    object VideoCover : MethodQuery(version = 1, { matcher { named("getSnsVideoThumbImagePath", "model.SnsVideoLogic") } })
}
