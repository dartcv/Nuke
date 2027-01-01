package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.moments.CommentPost
import me.dartcv.nuke.capability.spec.moments.DeletePost
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spec.moments.ListPosts
import me.dartcv.nuke.capability.spec.moments.PublishPost
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

class PostHandlersTest {
    /** A post with the names of WeChat's fields. */
    @Suppress("PropertyName", "unused")
    class Post(@JvmField val field_snsId: Long, @JvmField val field_userName: String, @JvmField var field_likeFlag: Int = 0, @JvmField var field_attrBuf: ByteArray? = null) {
        @JvmField var field_sourceType = 2
        fun getSnsId() = "sns_table_$field_snsId"
    }

    open class Request

    class ChangeRequest(id: Long, what: Int) : Request() {
        init {
            log += "change $id $what"
        }
    }

    @Suppress("UNUSED_PARAMETER", "unused")
    class Queue {
        fun add(request: Request): Boolean = true.also { enqueue() }
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Request?) = Unit
    }

    @Suppress("unused")
    class Storage {
        @JvmField val database = FakeDatabase.Database()
        fun get(id: Long): Post? = posts.find { it.field_snsId == id }
        fun update(id: Long, post: Post): Boolean = true.also { log += "update $id ${post.field_likeFlag}" }
    }

    @Suppress("UNUSED_PARAMETER", "unused")
    class NewPost(private val kind: Int, screen: android.content.Context?) {
        private var text = ""
        private val pictures = ArrayList<String>()
        fun text(text: String) = apply { this.text = text }
        fun picture(path: String, description: String): Boolean = pictures.add(File(path).name)
        fun commit(): Int = nextNumber.also { log += "post $kind '$text' $pictures" }
    }

    @Suppress("UNUSED_PARAMETER", "unused")
    object Host {
        private val storage = Storage()
        @JvmStatic fun storage() = storage
        @JvmStatic fun comment(post: Post, kind: Int, text: String, replyTo: Long, whom: String, back: Boolean, from: Int): Any? {
            log += "comment ${post.field_snsId} $kind '$text' $replyTo '$whom'"
            return null.also { enqueue() }
        }
        @JvmStatic fun unlike(id: String) = Unit.also { log += "unlike $id" }.also { enqueue() }
        @JvmStatic fun uploads(): Any = Uploads()
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @JvmStatic fun begin(list: String): Boolean = !isLoading.also { isLoading = true }
        @JvmStatic fun finish(list: String): Boolean = true.also { isLoading = false }
    }

    class Uploads {
        fun start() = Unit.also { log += "upload" }
    }

    private val hooks = FakeHooks()
    private val add = methodOf(Queue::class.java, "add")
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val found = mapOf(
        MomentsActionQueries.Storage to methodOf(Host::class.java, "storage"),
        MomentsActionQueries.Database to Storage::class.java.getField("database"),
        AccountQueries.Select to methodOf(FakeDatabase.Database::class.java, "select"),
        MomentsQueries.Get to methodOf(Storage::class.java, "get"),
        MomentsQueries.Update to methodOf(Storage::class.java, "update"),
        MomentsActionQueries.Comment to methodOf(Host::class.java, "comment"),
        MomentsActionQueries.Unlike to methodOf(Host::class.java, "unlike"),
        MomentsActionQueries.Change to ChangeRequest::class.java.getDeclaredConstructor(Long::class.java, Int::class.java),
        MomentsActionQueries.Refresh to Request::class.java.getDeclaredConstructor(),
        MomentsActionQueries.BeginLoading to methodOf(Host::class.java, "begin"),
        MomentsActionQueries.EndLoading to methodOf(Host::class.java, "finish"),
        MessageQueries.Queue to methodOf(Host::class.java, "queue"),
        MessageQueries.Enqueue to add,
        MessageQueries.RequestEnd to end,
        MomentsActionQueries.NewPost to NewPost::class.java.declaredConstructors.single(),
        MomentsActionQueries.SetText to methodOf(NewPost::class.java, "text"),
        MomentsActionQueries.AddPicture to methodOf(NewPost::class.java, "picture"),
        MomentsActionQueries.Publish to methodOf(NewPost::class.java, "commit"),
        MomentsActionQueries.Uploads to methodOf(Host::class.java, "uploads"),
        MomentsActionQueries.Upload to methodOf(Uploads::class.java, "start"),
    )
    private val host = FakeHost()
    private val like = LikePostHandler(hooks.service, host, FakeQueries(found, "moments.like")).apply { bootstrap() }
    private val comment = CommentPostHandler(hooks.service, host, FakeQueries(found, "moments.comment")).apply { bootstrap() }
    private val publish = PublishPostHandler(host, FakeQueries(found, "moments.publish")).apply { isPicture = { it.extension == "jpg" } }
    private val friend = Peer(PeerType.FRIEND, "wxid_a")
    private val request = Request()

    @Before fun reset() {
        FakeDatabase.reset()
        log.clear()
        posts = listOf(Post(5, "wxid_a", attr(comment(8, "wxid_b", "hi"))), Post(-1, "wxid_a", 1))
        enqueue = { hooks.end(add, Outcome.Returned(true), request) }
        nextNumber = 1
        isLoading = false
    }

    private fun Post(id: Long, author: String, state: ByteArray) = Post(id, author, 0, state)
    private fun attr(vararg comments: ByteArray) = ProtoWriter().bytes(9, ProtoWriter().string(1, "wxid_c").toByteArray())
        .apply { comments.forEach { bytes(12, it) } }.toByteArray()
    private fun comment(id: Long, author: String, text: String) =
        ProtoWriter().string(1, author).string(5, text).varint(6, 70).varint(7, id).string(9, "").toByteArray()

    private fun like(id: String, liked: Boolean = true, author: Peer = friend, context: FakeContext = FakeContext()) =
        RecordingReply<Unit>().also { like.handle(context, LikePost.Request(author, id, liked), it) }

    private fun ended(kind: Int, code: Int, text: String? = null, of: Request? = request) = hooks.end(end, Outcome.Returned(null), kind, code, text, of)

    @Test fun aLikeIsDoneWhenTheServerHasIt() {
        val reply = like("5")
        ended(0, 0, of = Request())
        assertEquals(listOf("comment 5 1 '' 0 ''") to emptyList<String>(), log to reply.log)
        ended(0, 0)
        ended(0, 0)
        assertEquals(listOf("comment 5 1 '' 0 ''", "update 5 1") to listOf("ok"), log to reply.log)
    }

    @Test fun aRefusedLikeChangesNothing() {
        val reply = like("5")
        ended(4, -12, "too often")
        assertEquals(listOf("comment 5 1 '' 0 ''") to listOf("rejected -12 too often"), log to reply.log)
    }

    @Test fun aLikeIsTakenBack() {
        val reply = like("18446744073709551615", liked = false)
        ended(0, 0)
        assertEquals(listOf("unlike sns_table_-1", "update -1 0") to listOf("ok"), log to reply.log)
        enqueue = {}
        posts.last().field_likeFlag = 1
        assertEquals("one that was never sent", listOf("ok"), like("18446744073709551615", liked = false).log)
    }

    @Test fun nothingToDoOrNothingToFind() {
        assertEquals(listOf("ok"), like("18446744073709551615").log)
        for (unknown in listOf("6", "0", "x")) assertEquals(listOf("NOT_FOUND false"), like(unknown).log)
        assertEquals("of somebody else", listOf("NOT_FOUND false"), like("5", author = Peer(PeerType.FRIEND, "wxid_b")).log)
        assertEquals(listOf("CANCELLED false"), like("5", context = FakeContext().apply { isCanceled = true }).log)
        host.account = null
        assertEquals(listOf("NOT_READY true"), like("5").log)
        assertEquals(emptyList<String>(), log)
    }

    @Test fun aCommentMayAnswerAnother() {
        fun send(replyTo: String?) = RecordingReply<Unit>().also { comment.handle(FakeContext(), CommentPost.Request(friend, "5", Element.Text("yes"), replyTo), it) }
        val replies = listOf(null, "8").map { send(it).also { ended(0, 0) } }
        assertEquals(listOf("comment 5 2 'yes' 0 ''", "comment 5 2 'yes' 8 'wxid_b'"), log)
        assertEquals(listOf("ok", "ok"), replies.flatMap { it.log })
        assertEquals(listOf("NOT_FOUND false"), send("9").log)
        enqueue = {}
        assertEquals(listOf("rejected 0 WeChat did not take the comment"), send(null).log)
    }

    private fun publish(text: String?, vararg pictures: String, context: FakeContext = FakeContext()) =
        RecordingReply<Unit>().also { publish.handle(context, PublishPost.Request(text?.let(Element::Text), pictures.toList()), it) }.log.single()

    @Test fun publishes() {
        val picture = File.createTempFile("picture", ".jpg").apply { deleteOnExit() }
        val other = File.createTempFile("other", ".txt").apply { deleteOnExit() }
        assertEquals("ok", publish("hello"))
        assertEquals("ok", publish(null, picture.path))
        assertEquals(listOf("post 2 'hello' []", "upload", "post 1 '' [${picture.name}]", "upload"), log)
        log.clear()
        assertEquals("INVALID_ARGUMENT false", publish(null))
        assertEquals("INVALID_ARGUMENT false", publish("hello", picture.path, other.path))
        assertEquals("INVALID_ARGUMENT false", publish("hello", "/no/such.jpg"))
        assertEquals(emptyList<String>(), log)
        nextNumber = 0
        assertEquals("rejected 0 WeChat did not store the post", publish("hello"))
        assertEquals(listOf("post 2 'hello' []"), log)
    }

    @Test fun onlyTheModuleMayPublishTheFilesOfApps() {
        for (path in listOf("/data/user/0/com.tencent.mm/image.jpg", "/sdcard/Android/data/com.tencent.mm/image.jpg", "/sdcard/../data/image.jpg")) {
            assertEquals("FORBIDDEN false", publish(null, path, context = FakeContext(Caller.Mcp("token"))))
        }
        assertEquals("INVALID_ARGUMENT false", publish(null, "/data/user/0/com.tencent.mm/image.jpg"))
    }

    @Test fun loadsNewPostsOneRequestAtATime() {
        val refresh = RefreshPostsHandler(hooks.service, host, FakeQueries(found, "moments.refresh")).apply { bootstrap() }
        fun ask() = RecordingReply<Unit>().also { refresh.handle(FakeContext(), Unit, it) }
        val first = ask()
        assertEquals(listOf("NOT_READY true"), ask().log)
        ended(4, 207)
        assertEquals("posts are missing in between", listOf("ok"), first.log)
        isLoading = false
        enqueue = { hooks.end(add, Outcome.Returned(false), request) }
        assertEquals(listOf("rejected 0 WeChat did not take the request") to false, ask().log to isLoading)
    }

    @Test fun deletesOnlyTheUsersOwnPosts() {
        val uid = checkNotNull(host.uid())
        posts = listOf(Post(5, "wxid_a"), Post(6, uid))
        val delete = DeletePostHandler(hooks.service, host, FakeQueries(found, "moments.delete")).apply { bootstrap() }
        fun ask(id: String) = RecordingReply<Unit>().also { delete.handle(FakeContext(), DeletePost.Request(id), it) }
        assertEquals(listOf("NOT_FOUND false"), ask("5").log)
        val reply = ask("6")
        assertEquals("the server has not answered", listOf("change 6 1") to emptyList<String>(), log to reply.log)
        ended(0, 0)
        assertEquals(listOf("ok"), reply.log)
    }

    @Test fun listsWhatIsOnThePhone() {
        val list = ListPostsHandler(host, FakeQueries(found, "moments.list"))
        fun ask(request: ListPosts.Request) = RecordingReply<ListPosts.Response>().also { list.handle(FakeContext(), request, it) }
        val content = ProtoWriter().string(5, "a walk").toByteArray()
        FakeDatabase.tables["SnsInfo"] = listOf(
            listOf(-1L, "wxid_a", 60L, 1, 1, content, attr(comment(8, "wxid_b", "hi"), comment(9, "gh_shop", "buy"))),
            listOf(5L, "gh_shop", 50L, 1, 0, content, null),
            listOf(6L, "wxid_b", 40L, 15, 0, ByteArray(0), null),
        )
        val post = ListPosts.Post(
            "18446744073709551615", friend, 60, 1, Element.Text("a walk"), true, listOf(Peer(PeerType.FRIEND, "wxid_c")),
            listOf(ListPosts.Comment("8", Peer(PeerType.FRIEND, "wxid_b"), 70, Element.Text("hi"), null)),
        )
        assertEquals(
            listOf(post, ListPosts.Post("6", Peer(PeerType.FRIEND, "wxid_b"), 40, 15, null, false, emptyList(), emptyList())),
            ask(ListPosts.Request()).value?.posts,
        )
        ask(ListPosts.Request(author = friend, offset = 20, limit = 10))
        assertEquals(listOf(true, false), FakeDatabase.asked.map { "sourceType & 2" in it.first })
        assertEquals(listOf(emptyList(), listOf("wxid_a")), FakeDatabase.asked.map { it.second })
        assertEquals(true, FakeDatabase.asked.last().first.endsWith("limit 10 offset 20"))
    }

    private companion object {
        val log = ArrayList<String>()
        var posts = emptyList<Post>()
        var enqueue: () -> Unit = {}
        var nextNumber = 1
        var isLoading = false
    }
}
