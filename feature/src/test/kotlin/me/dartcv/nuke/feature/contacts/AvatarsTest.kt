package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.Canvas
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

    @Test fun `round while it is drawn and as before afterwards`() {
        scope.install(RoundAvatars)
        val picture = RoundPicture("a")
        var drawn = 0f
        scope.call(draw, canvas, receiver = picture) { drawn = picture.corner; null }
        assertEquals(listOf(0.5f, 0.1f), listOf(drawn, picture.corner))
        scope.change(RoundAvatars.corners, 20)
        scope.call(draw, canvas, receiver = picture) { drawn = picture.corner; null }
        assertEquals(0.2f, drawn)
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
