package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.AvatarQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransparentAvatarTest {
    class Mode(private val mode: Int) : Intent() {
        override fun getIntExtra(name: String, defaultValue: Int) = mode
    }

    class CropPage(private val mode: Int) : Activity() {
        override fun getIntent(): Intent = Mode(mode)
    }

    object Pictures {
        @Suppress("UNUSED_PARAMETER") @JvmStatic fun save(picture: Bitmap?, quality: Int, format: CompressFormat, path: String, recycles: Boolean) = true
    }

    private val save = Pictures::class.java.methods.single { it.name == "save" }
    private val scope = FakeScope(mapOf(AvatarQueries.Save to save, AvatarQueries.CropPage to CropPage::class.java)).install(TransparentAvatar)

    private fun saved(): Any? {
        var format: Any? = null
        scope.call(save, emptyBitmap(), 100, CompressFormat.JPEG, "path", false) { format = it[2]; true }
        return format
    }

    private fun see(page: Activity, isFront: Boolean) = scope.fronts.forEach { it(page, isFront) }

    @Test fun `only what is cut for an avatar stays transparent`() {
        TransparentAvatar.mayBeTransparent = { true }
        assertEquals(CompressFormat.JPEG, saved())
        see(CropPage(1), true)
        assertEquals(CompressFormat.PNG, saved())
        TransparentAvatar.mayBeTransparent = { false }
        assertEquals(CompressFormat.JPEG, saved())
        TransparentAvatar.mayBeTransparent = { true }
        see(CropPage(1), false)
        assertEquals(CompressFormat.JPEG, saved())
        see(CropPage(3), true)
        assertEquals(CompressFormat.JPEG, saved())
        assertTrue(scope.failures.isEmpty())
    }
}
