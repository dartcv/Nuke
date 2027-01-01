package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.MomentsFileQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class PostFilesTest {
    class Scene(val name: String)

    @Suppress("unused", "UNUSED_PARAMETER")
    class Loader {
        fun load(size: Int, medium: String, scene: Scene, post: String): Boolean = true.also { log += "$medium ${scene.name} $post" }
        fun loadVideo(post: Any, medium: String, scene: Scene, isNow: Boolean, id: String): String = "".also { log += "$medium ${scene.name} $isNow" }
    }

    object Host {
        private val loader = Loader()
        @JvmStatic fun loader() = loader
        @JvmStatic fun path(medium: String): String = File(cache, medium).path
        @JvmStatic fun videoPath(post: String, medium: String): String? = path(medium).takeIf { post == "local" && File(it).exists() }
        @JvmStatic fun cover(medium: String): String = path("cover")
        @JvmStatic fun open(path: String): InputStream = FileInputStream(path)
        @JvmStatic fun convert(bytes: ByteArray, a: Int, b: Int): ByteArray = JPEG
    }

    class LocalPost(@JvmField val field_snsId: Long) {
        fun getLocalid() = "local"
    }

    @get:Rule val temporary = TemporaryFolder()

    private fun method(type: Class<*>, name: String) = type.declaredMethods.single { it.name == name }
    private val scope = FakeScope(
        mapOf(
            MomentsFileQueries.Loader to method(Host::class.java, "loader"),
            MomentsFileQueries.PicturePath to method(Host::class.java, "path"),
            MomentsFileQueries.LoadPicture to method(Loader::class.java, "load"),
            MomentsFileQueries.VideoPath to method(Host::class.java, "videoPath"),
            MomentsFileQueries.LoadVideo to method(Loader::class.java, "loadVideo"),
            MomentsFileQueries.VideoCover to method(Host::class.java, "cover"),
            MessageFileQueries.Open to method(Host::class.java, "open"),
            MessageFileQueries.ToPicture to method(Host::class.java, "convert"),
        ),
    )
    private var waits = 0
    private var arrive: (Int) -> Unit = {}
    private val files = PostFiles(scope) { arrive(++waits) }
    private val post = StoredPost(LocalPost(-1))
    private val target by lazy { temporary.newFolder("target") }

    @Before fun reset() {
        log.clear()
        cache = temporary.newFolder("cache")
    }

    private fun put(name: String, bytes: ByteArray) = File(cache, name).writeBytes(bytes)

    @Test
    fun picturesAreCopiedInTheirOrderAndInACommonFormat() {
        put("a", PNG)
        arrive = { if (it == 3) put("b", "wxgf....".toByteArray()) }
        val copies = checkNotNull(files.pictures(post, listOf("b", "a"), target))
        assertEquals(listOf("0.jpg", "1.png"), copies.map { it.name })
        assertEquals(listOf(JPEG.toList(), PNG.toList()), copies.map { it.readBytes().toList() })
        assertEquals(listOf("b timeline 18446744073709551615") to 3, log to waits)
    }

    @Test
    fun withoutOneOfThePicturesThereIsNoPost() {
        put("a", PNG)
        assertNull(files.pictures(post, listOf("a", "b"), target))
        assertEquals(60, waits)
    }

    @Test
    fun aVideoComesWithItsCover() {
        put("cover", PNG)
        arrive = { if (it == 2) put("film", byteArrayOf(1, 2, 3)) }
        val (video, cover) = checkNotNull(files.video(post, "film", target))
        assertEquals(listOf<Byte>(1, 2, 3) to "cover.png", video.readBytes().toList() to cover.name)
        assertEquals(listOf("film timeline true"), log)
    }

    private companion object {
        val log = ArrayList<String>()
        lateinit var cache: File
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0, 0, 0, 0, 0)
        val JPEG = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    }
}
