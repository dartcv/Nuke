package me.dartcv.nuke.feature.media

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.common.FakeFiles
import me.dartcv.nuke.feature.message.MessageMenuStandIn
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class FilesPanelTest {
    @Suppress("UNUSED_PARAMETER")
    object Bar {
        @JvmStatic fun name(button: View, id: String) = Unit
    }

    private val menu = MessageMenuStandIn()

    /** The names' endings and contents of what [panel] keeps after the user has saved a message with a file and one without. */
    private fun saved(panel: FeatureEntry, type: Int, path: String, content: String, item: Int): List<String> {
        FakeFiles.all.clear()
        FakeFiles.all[path] = content.toByteArray()
        val bar = mapOf(ChatInputQueries.NameButton to Bar::class.java.getDeclaredMethod("name", View::class.java, String::class.java))
        val scope = FakeScope(menu.results + FakeFiles.queries + bar).install(panel)
        for (name in listOf("x", "gone")) {
            menu.open(scope, TableMessage(type, field_imgPath = name))
            menu.tap(scope, item)
        }
        assertEquals("the user hears about both", 2, scope.toasts.size)
        return SavedFiles(scope.folder).all().map { "${it.extension} ${it.readText()}" }
    }

    @Test fun stickersOfAChatCanBeKept() =
        assertEquals(listOf("gif GIF89awxgf1"), saved(StickerPanel, StoredMessage.STICKER, "STICKER/x", "wxgf1", R.string.menu_save_sticker_panel))

    @Test fun voicesOfAChatCanBeKept() =
        assertEquals(listOf("silk \u0002#!SILK_V3 a"), saved(VoicePanel, StoredMessage.VOICE, "AUDIO/x", "\u0002#!SILK_V3 a", R.string.menu_save_voice_panel))
}
