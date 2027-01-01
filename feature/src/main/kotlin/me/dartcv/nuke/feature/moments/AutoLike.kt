package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Likes the new posts of chosen friends when WeChat loads them. */
@Feature(id = "moments.auto_like", category = Category.MOMENTS, hotToggle = true)
@Requires(capabilities = [GetAccount::class, LikePost::class], events = [PostReceived::class])
object AutoLike : FeatureEntry {
    /** Nobody when it is empty. */
    val people = peerListOption(groups = false)
    val most = intOption(default = 20, range = 1..200)

    override fun FeatureScope.install() = NewPosts(this, people, most, R.string.feature_moments_auto_like_done, 5_000L..30_000L) {
        caps.newCall(LikePost, LikePost.Request(it.author, it.postId)).execute()
    }.start()
}
