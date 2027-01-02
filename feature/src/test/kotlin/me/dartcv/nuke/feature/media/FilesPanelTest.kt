package me.dartcv.nuke.feature.media

import android.app.Activity
import android.view.View
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FileTray
import me.dartcv.nuke.feature.chat.ChatButton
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

    private fun scope(): FakeScope {
        FakeFiles.all.clear()
        val bar = mapOf(ChatInputQueries.NameButton to Bar::class.java.getDeclaredMethod("name", View::class.java, String::class.java))
        return FakeScope(menu.results + FakeFiles.queries + bar)
    }

    /** The names' endings and contents of what [panel] keeps after the user has saved a message with a file and one without. */
    private fun saved(panel: FeatureEntry, type: Int, path: String, content: String, item: Int): List<String> {
        val scope = scope().install(panel)
        FakeFiles.all[path] = content.toByteArray()
        for (name in listOf("x", "gone")) {
            menu.open(scope, TableMessage(type, field_imgPath = name))
            menu.tap(scope, item)
        }
        assertEquals("the user hears about both", 2, scope.toasts.size)
        return contents(scope)
    }

    private fun contents(scope: FakeScope) = SavedFiles(scope.folder).run { packs().flatMap { it.files }.map { item -> file(item.id).let { "${it.extension} ${it.readText()}" } } }

    @Test fun stickersOfAChatCanBeKept() =
        assertEquals(listOf("gif GIF89awxgf1"), saved(StickerPanel, StoredMessage.STICKER, "STICKER/x", "wxgf1", R.string.menu_save_sticker_panel))

    @Test fun voicesOfAChatCanBeKept() =
        assertEquals(listOf("silk \u0002#!SILK_V3 a"), saved(VoicePanel, StoredMessage.VOICE, "AUDIO/x", "\u0002#!SILK_V3 a", R.string.menu_save_voice_panel))

    @Test fun withSeveralPacksTheUserIsAskedForOne() {
        val scope = scope().install(StickerPanel).apply { showsDialogs = true }
        SavedFiles(scope.folder).addPack("Cats")
        FakeFiles.all["STICKER/x"] = "GIF89a1".toByteArray()
        menu.open(scope, TableMessage(StoredMessage.STICKER, field_imgPath = "x"))
        menu.tap(scope, R.string.menu_save_sticker_panel)
        assertEquals("nothing before the answer", emptyList<String>(), contents(scope))
        scope.runPosted()
        val question = scope.dialogs.single()
        assertEquals(listOf("#${R.string.web_tray_first}", "Cats"), question.items)
        question.onItem(1)
        assertEquals(listOf(0, 1), SavedFiles(scope.folder).packs().map { it.files.size })
        assertEquals(1, scope.toasts.size)
    }

    /** What holding the button opens in the chat with a friend. */
    private fun open(scope: FakeScope, panel: FilesPanel = StickerPanel.Panel(scope)): FileTray {
        scope.showsDialogs = true
        panel.install(ChatButton.STICKERS, StoredMessage.STICKER, R.string.menu_save_sticker_panel)
        panel.open(Activity(), Peer(PeerType.FRIEND, "wxid_a"))
        return checkNotNull(scope.dialogs.last().tray)
    }

    @Test fun aFileIsSentToTheChat() {
        val scope = scope()
        val saved = SavedFiles(scope.folder)
        saved.addPack("Cats")
        saved.add("Cats", "a.gif") { it.write(1) }
        val tray = open(scope)
        tray.send("Cats/a.gif")
        val request = scope.calls.single().request as SendMessage.Request
        assertEquals("wxid_a" to Element.Sticker(saved.file("Cats/a.gif").path), request.peer.id to request.content)
        scope.calls.single().callback(CapResult.Err(CapError(ErrorCode.INTERNAL, "no")))
        assertEquals(1, scope.toasts.size)
    }

    @Test fun theSwitchesAreOptionsOfTheFeature() {
        val scope = scope()
        val tray = open(scope)
        assertEquals(mapOf("double_tap" to false, "close_after" to true, "large" to false), tray.switches())
        tray.switch("double_tap", true)
        assertEquals(true, scope.values[StickerPanel.doubleTap])
        assertEquals("the page hears of it", 1, scope.refreshes)
        assertEquals(setOf("double_tap", "close_after"), scope().let { open(it, VoicePanel.Panel(it)) }.switches().keys)
    }

    @Test fun aPictureThatIsSmallStaysAsItIs() {
        val scope = scope()
        val saved = SavedFiles(scope.folder)
        saved.add("", "a.gif") { it.write("GIF89a".toByteArray()) }
        saved.add("", "b.txt") { it.write("text".toByteArray()) }
        assertEquals(mapOf("a.gif" to "data:image/gif;base64,R0lGODlh"), open(scope).pictures(listOf("a.gif", "b.txt", "gone.gif")))
    }
}
