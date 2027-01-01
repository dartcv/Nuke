package me.dartcv.nuke.feature.message

import android.app.Activity
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.FakeFiles
import me.dartcv.nuke.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Test

class StickerAsPictureTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results + FakeFiles.queries)

    @Test fun opensTheDecodedPicture() {
        val opened = ArrayList<String>()
        with(StickerAsPicture) { scope.installWith({ Activity() }) { _, file -> opened += "${file.extension} ${file.readText()}" } }
        FakeFiles.all.clear()
        FakeFiles.all["STICKER/x"] = "GIF89a...".toByteArray()
        for (path in listOf("x", "gone")) {
            menu.open(scope, TableMessage(47, field_imgPath = path))
            menu.tap(scope, R.string.menu_as_picture)
            scope.runPosted()
        }
        assertEquals(listOf("gif GIF89a..."), opened)
        assertEquals(1, scope.toasts.size)
        assertEquals(false, R.string.menu_as_picture in menu.open(scope, TableMessage(3)))
    }
}
