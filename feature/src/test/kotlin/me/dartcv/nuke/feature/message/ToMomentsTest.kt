package me.dartcv.nuke.feature.message

import android.app.Activity
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.FakeFiles
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

class ToMomentsTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results + FakeFiles.queries + mapOf(MomentsQueries.Editor to Activity::class.java))
    private val posts = ArrayList<Map<String, Any>>()

    @Before fun install() {
        FakeFiles.all.clear()
        with(ToMoments) { scope.installWith({ Activity() }, { _, picture -> picture.writeText("frame") }) { _, post -> posts += post } }
    }

    private fun post(message: TableMessage): Map<String, Any>? {
        menu.open(scope, message)
        menu.tap(scope, R.string.menu_to_moments)
        scope.runPosted()
        return posts.removeLastOrNull()
    }

    private fun link(url: String, type: Int = 5) = TableMessage(49, "<msg><appmsg><title>A &amp; B</title><type>$type</type><url>$url</url></appmsg></msg>")

    @Test fun textsAndLinks() {
        assertEquals(mapOf("Ksnsupload_type" to 9, "Kdescription" to "hello"), post(TableMessage(1, "wxid_b:\nhello", field_talker = "1@chatroom")))
        assertEquals(mapOf("Ksnsupload_type" to 1, "Ksnsupload_link" to "https://a.b/c", "Ksnsupload_title" to "A & B"), post(link("https://a.b/c")))
    }

    @Test fun picturesAndVideosAreCopied() {
        FakeFiles.all["PICTURE/x"] = "\u00ff\u00d8\u00ffpicture".toByteArray(Charsets.ISO_8859_1)
        FakeFiles.all["VIDEO/x"] = "1234ftypmp42....".toByteArray()
        val picture = post(TableMessage(3, field_imgPath = "x"))!!["sns_kemdia_path_list"] as List<*>
        assertEquals("jpg", File(picture.single() as String).extension)
        val video = post(TableMessage(43, field_imgPath = "x"))!!
        assertEquals(14, video["Ksnsupload_type"])
        assertEquals(listOf("1234ftypmp42....", "frame"), listOf("KSightPath", "KSightThumbPath").map { File(video[it] as String).readText() })
    }

    @Test fun saysWhatIsNotLoaded() {
        assertEquals(null, post(TableMessage(3, field_imgPath = "gone")))
        assertEquals(1, scope.toasts.size)
    }

    @Test fun standsOnlyWithWhatCanBePosted() {
        val messages = listOf(TableMessage(1), link("https://a.b"), link("weixin://a"), link("https://a.b", type = 33), TableMessage(34), TableMessage(47))
        assertEquals(listOf(true, true, false, false, false, false), messages.map { R.string.menu_to_moments in menu.open(scope, it) })
    }
}
