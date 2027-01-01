package me.dartcv.nuke.feature.message

import android.app.Activity
import android.content.Context
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.FakeFiles
import me.dartcv.nuke.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SaveFilesTest {
    private class Screen : Activity() {
        override fun getApplicationContext(): Context = this
    }

    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results + FakeFiles.queries).apply { front = Screen() }
    private val saved = ArrayList<String>()

    @Before fun install() {
        FakeFiles.all.clear()
        with(SaveFiles) { scope.installWith { name, file -> name.also { saved += "$name ${file.type.mime}" } } }
    }

    private fun save(message: TableMessage) {
        menu.open(scope, message)
        menu.tap(scope, R.string.menu_save)
    }

    @Test fun savesUnderAName() {
        FakeFiles.all["AUDIO/x"] = "#!AMR\n".toByteArray()
        FakeFiles.all["FILE/null"] = "text".toByteArray()
        save(TableMessage(34, field_imgPath = "x", field_createTime = 0))
        save(TableMessage(1090519089, "<msg><appmsg><title>../a:b.txt</title><type>6</type></appmsg></msg>"))
        assertEquals(true, saved[0].matches(Regex("\\d{8}_\\d{6}\\.amr audio/amr")))
        assertEquals("the sender chose the name", ".._a_b.txt application/octet-stream", saved[1])
        assertEquals(2, scope.toasts.size)
    }

    @Test fun saysWhatIsNotHere() {
        save(TableMessage(34, field_imgPath = "x"))
        assertEquals(emptyList<String>() to 1, saved to scope.toasts.size)
    }

    @Test fun standsWithTheChosenKinds() {
        scope.values[SaveFiles.kinds] = setOf(SaveFiles.Kind.VOICE)
        val file = TableMessage(49, "<msg><appmsg><type>6</type></appmsg></msg>")
        assertEquals(listOf(true, false, false, false), listOf(TableMessage(34), TableMessage(3), file, TableMessage(1)).map { R.string.menu_save in menu.open(scope, it) })
        scope.values[SaveFiles.kinds] = setOf(SaveFiles.Kind.FILE)
        assertEquals(true, R.string.menu_save in menu.open(scope, file))
    }
}
