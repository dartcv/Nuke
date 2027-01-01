package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class QrHistoryTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun read(page: Any?, text: String?, mode: Int, source: Int, scene: Int) = Unit
    }

    private val number = Int::class.javaPrimitiveType
    private val read = Host::class.java.getDeclaredMethod("read", Any::class.java, String::class.java, number, number, number)
    private val scope = FakeScope(mapOf(SystemQueries.ReadCode to read)).apply { showsDialogs = true }.install(QrHistory)

    private fun shown(): List<String> {
        scope.dialogs.clear()
        scope.tap(QrHistory.show)
        scope.runPosted()
        return scope.dialogs.singleOrNull()?.sections?.single()?.rows?.map { it.value }.orEmpty()
    }

    @Test fun codesAreKeptUntilTheUserClearsThem() {
        assertEquals(emptyList<String>(), shown())
        assertEquals("says so", 1, scope.toasts.size)
        scope.call(read, null, "https://a.example", 1, 0, 4, receiver = Host())
        scope.call(read, null, "wxp://b", 1, 1, 34, receiver = Host())
        scope.call(read, null, "", 1, 1, 34, receiver = Host())
        assertEquals("the newest first", listOf("wxp://b", "https://a.example"), shown())
        scope.dialogs.single().answer(button = 0, chosen = emptyList())
        assertEquals(emptyList<String>(), shown())
    }

    @Test fun whereItWasReadIsTheUsersWay() {
        // NoQrLimit makes the camera of it for WeChat; it came first here.
        FakeScope(mapOf(SystemQueries.ReadCode to read)).install(NoQrLimit).install(QrHistory).apply {
            showsDialogs = true
            call(read, null, "code", 1, 1, 34, receiver = Host())
            tap(QrHistory.show)
            runPosted()
            assertEquals("album", true, dialogs.single().sections.single().rows.single().label.endsWith("#${me.dartcv.nuke.i18n.R.string.feature_other_qr_history_album}"))
        }
    }
}
