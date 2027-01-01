package me.dartcv.nuke.feature.moments

import android.app.Activity
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.capability.spec.moments.PublishPost
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.editLinkPost
import me.dartcv.nuke.feature.common.editPost
import me.dartcv.nuke.feature.common.editVideoPost
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsFileQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.security.MessageDigest

/**
 * The menu of a post opens WeChat's editor with the same text and pictures, video or link, or publishes them at once. New texts and
 * pictures of chosen friends are published without being asked for.
 */
@Feature(id = "moments.repost", category = Category.MOMENTS, hotToggle = true)
@Requires(
    queries = [
        MomentsQueries.OfRow::class, MomentsQueries.PostOfTouch::class, MomentsQueries.Menu::class, MomentsQueries.PicturesMenu::class,
        MomentsQueries.MenuTaps::class, MomentsQueries.PicturesMenuTap::class, MomentsFileQueries.Loader::class, MomentsFileQueries.PicturePath::class,
        MomentsFileQueries.LoadPicture::class, MomentsFileQueries.VideoPath::class, MomentsFileQueries.LoadVideo::class,
        MomentsFileQueries.VideoCover::class, MessageFileQueries.Open::class, MessageFileQueries.ToPicture::class,
        MomentsQueries.Get::class, MomentsActionQueries.Storage::class,
    ],
    capabilities = [GetAccount::class, PublishPost::class],
    events = [PostReceived::class],
)
object Repost : FeatureEntry {
    /** Without the editor, for texts and pictures. */
    val atOnce = boolOption(false)

    /** Whose new posts are published without the user, and how many of them a day. Nobody when it is empty. */
    val people = peerListOption(groups = false)
    val most = intOption(default = 3, range = 1..20)

    private val KINDS = setOf(PostContent.PICTURES, PostContent.TEXT, PostContent.LINK, PostContent.VIDEO, PostContent.LIVE_PICTURES)
    private val WITHOUT_EDITOR = setOf(PostContent.PICTURES, PostContent.TEXT, PostContent.LIVE_PICTURES)
    private const val DAY_MS = 24 * 60 * 60_000L

    override fun FeatureScope.install() {
        val files = PostFiles(this)
        addToPostMenu(R.string.menu_repost, "share", fits = { it.kind in KINDS }) { post ->
            ui.toast(R.string.notice_repost_loading)
            background { repost(files, post) }
        }
        NewPosts(this, people, most, R.string.feature_moments_repost_done, 60_000L..300_000L) { republish(files, it) }.start()
    }

    private fun FeatureScope.republish(files: PostFiles, received: PostReceived.Payload): CapResult<Unit>? {
        if (received.kind !in WITHOUT_EDITOR) return null
        val storage = Members.invoke(queries.method(MomentsActionQueries.Storage), null)
        // The author may have deleted it meanwhile.
        val post = Members.invoke(queries.method(MomentsQueries.Get), storage, received.postId.toULong().toLong())?.let(::StoredPost) ?: return null
        val folder = newFolder()
        try {
            val pictures = picturesOf(files, post, folder) ?: return null
            return caps.newCall(PublishPost, requestOf(post.text, pictures)).execute()
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun FeatureScope.repost(files: PostFiles, post: StoredPost) {
        val folder = newFolder()
        when (post.kind) {
            PostContent.VIDEO -> {
                val medium = PostContent(post).media.firstOrNull()
                val (video, cover) = medium?.let { files.video(post, it, folder) } ?: return failed(R.string.notice_repost_no_video)
                val hash = md5Of(video)
                inFront { it.editVideoPost(post.text, video, hash, cover) }
            }
            PostContent.LINK -> {
                val content = PostContent(post)
                val cover = files.pictures(post, content.media.take(1), folder)?.firstOrNull()
                inFront { it.editLinkPost(post.text, content.url, content.title, cover) }
            }
            else -> {
                val pictures = picturesOf(files, post, folder) ?: return failed(R.string.notice_repost_no_pictures)
                if (!config[atOnce]) return inFront { it.editPost(post.text, pictures) }
                caps.newCall(PublishPost, requestOf(post.text, pictures)).enqueue {
                    ui.toast(if (it is CapResult.Ok) R.string.notice_repost_done else R.string.notice_repost_failed)
                }
            }
        }
    }

    /** The editor of an earlier post may still be open and need its files, so they stay for a day. */
    private fun FeatureScope.newFolder(): File {
        val now = System.currentTimeMillis()
        val all = File(folder, "files")
        all.listFiles().orEmpty().filter { now - it.lastModified() > DAY_MS }.forEach(File::deleteRecursively)
        return File(all, "$now").apply { mkdirs() }
    }

    private fun picturesOf(files: PostFiles, post: StoredPost, folder: File): List<File>? =
        if (post.kind == PostContent.TEXT) emptyList() else files.pictures(post, PostContent(post).media, folder)

    private fun requestOf(text: String, pictures: List<File>) =
        PublishPost.Request(text.ifEmpty { null }?.let(Element::Text), pictures.map { it.path })

    private fun FeatureScope.failed(reason: Int) = Unit.also { post { ui.toast(reason) } }

    private fun FeatureScope.inFront(open: (Activity) -> Unit) = Unit.also { post { ui.activity?.let(open) } }

    private fun md5Of(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it > 0 } ?: break)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
