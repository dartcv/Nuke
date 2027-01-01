package me.dartcv.nuke.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PicturePickerTest {
    @Test fun picturesKeepTheirShape() {
        assertEquals(512 to 256, PicturePicker.fit(4000, 2000, 512))
        assertEquals(256 to 512, PicturePicker.fit(2000, 4000, 512))
        assertEquals("small ones stay", 512 to 3, PicturePicker.fit(512, 3, 512))
        assertEquals("never nothing", 512 to 1, PicturePicker.fit(100_000, 5, 512))
        assertEquals("no overflow", 2048 to 2048, PicturePicker.fit(2_000_000, 2_000_000, 2048))
    }
}
