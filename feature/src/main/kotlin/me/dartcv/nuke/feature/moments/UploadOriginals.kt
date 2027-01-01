package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.MomentsUploadQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg

/**
 * Uploads pictures in their full size. WeChat still converts them, so that they have neither the place where they were taken nor
 * other notes of the camera in them, which the file itself would give away to all who see the post.
 */
@Feature(id = "moments.upload_originals", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsUploadQueries.MakePicture::class, MomentsUploadQueries.Convert::class, MomentsUploadQueries.IsConverted::class])
object UploadOriginals : FeatureEntry {
    override fun FeatureScope.install() {
        val convert = queries.method(MomentsUploadQueries.Convert)
        val isConverted = queries.method(MomentsUploadQueries.IsConverted)
        // Afterwards, since WeChat makes the folder too, and when this fails its own smaller picture stays.
        after(MomentsUploadQueries.MakePicture) {
            val made = arg<String>(0) + arg<String>(2)
            // On a phone for which the servers want another format WeChat's picture is the only one that they surely take.
            if ((outcome as? Outcome.Returned)?.value == true && Members.invoke(isConverted, null, made) == true) Members.invoke(convert, null, args[1], made)
        }
    }
}
