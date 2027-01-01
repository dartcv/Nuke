package me.dartcv.nuke.feature.look

import org.junit.Assert.assertEquals
import org.junit.Test

class PictureTest {
    @Test fun thePictureCoversTheAreaFromItsMiddle() {
        assertEquals(Picture.Place(2f, -50f, 0f), Picture.cover(100, 100, 100, 200))
        assertEquals(Picture.Place(2f, 0f, -100f), Picture.cover(100, 200, 200, 200))
    }

    @Test fun pagesForPicturesAndOtherAppsStayPlain() {
        val covered = listOf(
            "com.tencent.mm.ui.LauncherUI", "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI", "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI",
            "com.tencent.mm.plugin.scanner.ui.BaseScanUI", "com.example.Page",
        ).filter(Background::isCovered)
        assertEquals(listOf("com.tencent.mm.ui.LauncherUI", "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI"), covered)
        assertEquals(25, Background.opacity(10))
    }
}
