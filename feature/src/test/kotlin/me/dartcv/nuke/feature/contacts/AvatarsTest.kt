package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.AvatarQueries
import org.junit.Assert.assertEquals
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

    private val draw = RoundPicture::class.java.getMethod("draw", Canvas::class.java)
    private val put = RoundPicture::class.java.getMethod("put", Canvas::class.java, Bitmap::class.java)
    private val scope = FakeScope(mapOf(AvatarQueries.Draw to draw, AvatarQueries.Put to put)).apply { showsDialogs = true }
    private val canvas = Canvas()

    /** Stands for both of WeChat's drawables, the old one and the one that loads its picture by itself. */
    open class Shown : Drawable() {
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    class Loaded : Shown() {
        override fun draw(canvas: Canvas) = Unit
    }

    @Test fun `both kinds of avatars are cut while they are drawn and nothing else is`() {
        val steps = ArrayList<String>()
        val page = object : Canvas() {
            override fun save() = 3.also { steps += "save" }
            override fun restoreToCount(count: Int) = Unit.also { steps += "restore $count" }
        }
        RoundAvatars.cut = { on, picture, corner -> steps += "cut ${on === page} ${picture.javaClass.simpleName} $corner" }
        val old = Shown::class.java.getDeclaredMethod("draw", Canvas::class.java)
        val loaded = Loaded::class.java.getDeclaredMethod("draw", Canvas::class.java)
        val scope = FakeScope(mapOf(AvatarQueries.Draw to old, AvatarQueries.DrawLoaded to loaded))
        scope.install(RoundAvatars)

        scope.call(old, page, receiver = Shown()) { steps += "draw"; null }
        assertEquals(listOf("save", "cut true Shown 0.5", "draw", "restore 3"), steps)
        steps.clear()
        scope.change(RoundAvatars.corners, 20)
        scope.call(loaded, page, receiver = Loaded()) { steps += "draw"; null }
        assertEquals(listOf("save", "cut true Loaded 0.2", "draw", "restore 3"), steps)
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `the chosen ones have another picture until it is taken back`() {
        val made = ArrayList<String>()
        LocalAvatars.round = { file, corner -> emptyBitmap().also { made += file.readText() + corner } }
        val own = emptyBitmap()
        fun drawn(id: String?): Any? {
            var used: Any? = null
            scope.call(put, canvas, own, receiver = RoundPicture(id)) { used = it[1]; null }
            return used
        }
        scope.install(LocalAvatars)
        scope.tap(LocalAvatars.give)
        assertEquals("there is no picture yet", 0, scope.dialogs.size)

        scope.change(LocalAvatars.picture, File.createTempFile("picture", null).apply { deleteOnExit(); writeText("cat") })
        scope.tap(LocalAvatars.give)
        scope.dialogs.last().answer(1, emptyList(), picked = listOf("a", "1@chatroom"))
        scope.runPosted()
        val other = drawn("a")
        assertNotSame(own, other)
        assertSame("made once", other, drawn("a"))
        assertEquals(listOf("cat0.1"), made)
        assertSame(own, drawn("b"))
        assertSame(own, drawn(null))

        scope.tap(LocalAvatars.takeBack)
        assertEquals(setOf("a", "1@chatroom"), scope.dialogs.last().peers!!.chosen.toSet())
        scope.dialogs.last().answer(1, emptyList(), picked = listOf("a"))
        scope.runPosted()
        assertSame(own, drawn("a"))
        assertNotSame(own, drawn("1@chatroom"))
        assertTrue(scope.failures.isEmpty())
    }
}

/** Android's own class has no constructor to use. */
internal fun emptyBitmap(): Bitmap {
    val constructor = Bitmap::class.java.declaredConstructors.minBy { it.parameterCount }.apply { isAccessible = true }
    val arguments = constructor.parameterTypes.map<Class<*>, Any?> { if (it.isPrimitive) Array.get(Array.newInstance(it, 1), 0) else null }
    return constructor.newInstance(*arguments.toTypedArray()) as Bitmap
}
