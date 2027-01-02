package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.PeerPicture
import me.dartcv.nuke.query.defs.AvatarQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Array

class AvatarsTest {
    open class Picture(@Suppress("unused") @JvmField var id: String?) {
        @Suppress("unused") @JvmField var scale = 1f
    }

    @Suppress("UNUSED_PARAMETER")
    class RoundPicture(id: String?) : Picture(id) {
        @JvmField var corner = 0.1f
        fun draw(canvas: Canvas) = Unit
        fun put(canvas: Canvas, bitmap: Bitmap) = Unit
    }

    /** Stands for the drawable that loads its picture by itself. */
    class Loaded(@Suppress("unused") @JvmField var room: String?, @JvmField var id: String?) : Drawable() {
        @Suppress("unused") @JvmField var corner = 0.5f
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Stands for the old one, as far as it is drawn. */
    class Old : Drawable() {
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private val steps = ArrayList<String>()
    private val pictures = ArrayList<Bitmap>()
    private val page = object : Canvas() {
        override fun save() = 3.also { steps += "save" }
        override fun restore() = Unit.also { steps += "restore" }
        override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) = Unit.also { steps += "own"; pictures += bitmap }
    }
    private val loaded = Loaded::class.java.getDeclaredMethod("draw", Canvas::class.java)

    private val draw = RoundPicture::class.java.getMethod("draw", Canvas::class.java)
    private val put = RoundPicture::class.java.getMethod("put", Canvas::class.java, Bitmap::class.java)
    private val found = mapOf(
        AvatarQueries.Draw to draw, AvatarQueries.Put to put, AvatarQueries.DrawLoaded to loaded, AvatarQueries.LoadedId to Loaded::class.java.getField("id"),
    )
    private val scope = FakeScope(found)
    private val canvas = Canvas()

    @Test fun `both kinds of avatars are cut while they are drawn and nothing else is`() {
        RoundAvatars.cut = { on, picture, corner -> steps += "cut ${on === page} ${picture.javaClass.simpleName} $corner" }
        val old = Old::class.java.getDeclaredMethod("draw", Canvas::class.java)
        val scope = FakeScope(mapOf(AvatarQueries.Draw to old, AvatarQueries.DrawLoaded to loaded))
        scope.install(RoundAvatars)

        scope.call(old, page, receiver = Old()) { steps += "draw"; null }
        assertEquals(listOf("save", "cut true Old 0.5", "draw", "restore"), steps)
        steps.clear()
        scope.change(RoundAvatars.corners, 20)
        scope.call(loaded, page, receiver = Loaded(null, "a")) { steps += "draw"; null }
        assertEquals(listOf("save", "cut true Loaded 0.2", "draw", "restore"), steps)
        assertTrue(scope.failures.isEmpty())
    }

    private fun give(vararg pictures: Pair<String, String>) = scope.change(LocalAvatars.pictures, pictures.map { (id, picture) -> PeerPicture(id, picture) })

    @Test fun `what loads its picture by itself shows the chosen one instead and loads nothing`() {
        val made = ArrayList<String>()
        LocalAvatars.round = { picture, corner -> emptyBitmap().also { made += picture + corner } }
        fun drawn(id: String?): List<String> {
            steps.clear()
            scope.call(loaded, page, receiver = Loaded("b", id)) { steps += "draw"; null }
            return steps.toList()
        }
        scope.install(LocalAvatars)
        assertEquals(listOf("draw"), drawn("a"))
        give("a" to "cat")
        assertEquals(listOf("own"), drawn("a"))
        assertEquals(listOf("own"), drawn("a"))
        assertSame("made once", pictures[0], pictures[1])
        assertEquals("with WeChat's own corners", listOf("cat0.5"), made)
        assertEquals("the group does not matter", listOf("draw"), drawn("b"))
        assertEquals(listOf("draw"), drawn(null))
        give("a" to "dog")
        assertEquals(listOf("own"), drawn("a"))
        assertEquals("another picture is made anew", listOf("cat0.5", "dog0.5"), made)
        give()
        assertEquals(listOf("draw"), drawn("a"))
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `WeChat draws its own when the chosen one cannot be read`() {
        LocalAvatars.round = { _, _ -> null }
        scope.install(LocalAvatars)
        give("a" to "broken")
        scope.call(loaded, page, receiver = Loaded(null, "a")) { steps += "draw"; null }
        assertEquals(listOf("draw"), steps)
    }

    @Test fun `the chosen ones are cut too, whichever feature was there first`() {
        RoundAvatars.cut = { _, _, _ -> steps += "cut" }
        LocalAvatars.round = { _, _ -> emptyBitmap() }
        scope.install(LocalAvatars)
        give("a" to "cat")
        scope.install(RoundAvatars)
        scope.call(loaded, page, receiver = Loaded(null, "a")) { steps += "draw"; null }
        assertEquals(listOf("save", "cut", "own", "restore"), steps)
    }

    @Test fun `the old drawable gets another picture to put on the canvas`() {
        LocalAvatars.round = { _, _ -> emptyBitmap() }
        val own = emptyBitmap()
        fun drawn(id: String?): Any? {
            var used: Any? = null
            scope.call(put, canvas, own, receiver = RoundPicture(id)) { used = it[1]; null }
            return used
        }
        scope.values[LocalAvatars.pictures] = listOf(PeerPicture("a", "cat"), PeerPicture("1@chatroom", "cat"))
        scope.install(LocalAvatars)
        val other = drawn("a")
        assertNotSame(own, other)
        assertSame("made once", other, drawn("a"))
        assertNotSame(own, drawn("1@chatroom"))
        assertSame(own, drawn("b"))
        assertSame(own, drawn(null))
        give("1@chatroom" to "cat")
        assertSame(own, drawn("a"))
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `the files of version 2_0_0 become entries once`() {
        LocalAvatars.encode = { file -> file.readText().takeIf { it != "broken" } }
        fun file(place: String, text: String) = File(scope.folder, place).apply { parentFile!!.mkdirs(); writeText(text) }
        val files = listOf(file("avatars/a", "old"), file("avatars/b", "dog"), file("avatars/c", "broken"))
        val source = file("picture-5/cat.jpg", "cat")
        scope.values[LocalAvatars.pictures] = listOf(PeerPicture("a", "cat"))
        var whenStored: List<Boolean>? = null
        scope.config.onChange { whenStored = files.map { it.exists() } }
        scope.install(LocalAvatars)
        assertEquals("a file stays until its picture is stored", listOf(false, true, true), whenStored)
        assertEquals("what the user has set since stays", listOf(PeerPicture("a", "cat"), PeerPicture("b", "dog")), scope.config[LocalAvatars.pictures])
        assertEquals(listOf(false, false, true), files.map { it.exists() })
        assertFalse(source.exists())
    }

    @Test fun `files that are too many stay`() {
        LocalAvatars.encode = { it.readText() }
        val most = LocalAvatars.pictures.maxItems
        val files = List(most + 1) { File(scope.folder, "avatars/wxid_$it").apply { parentFile!!.mkdirs(); writeText("cat") } }
        scope.install(LocalAvatars)
        assertEquals(most, scope.config[LocalAvatars.pictures].size)
        assertEquals(1, files.count { it.exists() })
    }
}

/** Android's own class has no constructor to use. */
internal fun emptyBitmap(): Bitmap {
    val constructor = Bitmap::class.java.declaredConstructors.minBy { it.parameterCount }.apply { isAccessible = true }
    val arguments = constructor.parameterTypes.map<Class<*>, Any?> { if (it.isPrimitive) Array.get(Array.newInstance(it, 1), 0) else null }
    return constructor.newInstance(*arguments.toTypedArray()) as Bitmap
}
