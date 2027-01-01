package me.dartcv.nuke.feature.media

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MessageSendQueries
import me.dartcv.nuke.query.defs.StickerQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaTest {
    /** An intent with what was put into it. */
    private class Extras(vararg extras: Pair<String, Any>) : Intent() {
        val all = hashMapOf(*extras)
        override fun getStringExtra(name: String) = all[name] as String?
        override fun getIntExtra(name: String, other: Int) = all[name] as Int? ?: other
        override fun putExtra(name: String, value: Int): Intent = apply { all[name] = value }
        override fun putExtra(name: String, value: Boolean): Intent = apply { all[name] = value }
    }

    private class Page(private val extras: Intent) : Activity() {
        override fun getIntent() = extras
        public override fun onCreate(state: Bundle?) = Unit
    }

    private val create = Page::class.java.getDeclaredMethod("onCreate", Bundle::class.java)

    private fun FakeScope.open(vararg extras: Pair<String, Any>): Map<String, Any> = Extras(*extras).also { call(create, null, receiver = Page(it)) }.all

    class PickerArguments {
        fun getInitialSendOriginal() = false
    }

    @Test fun chatsStartWithOriginals() {
        val starts = PickerArguments::class.java.getDeclaredMethod("getInitialSendOriginal")
        val scope = FakeScope(mapOf(MediaQueries.OpenAlbum to create, MediaQueries.StartsWithOriginals to starts)).install(SendOriginals)
        assertEquals(true, scope.open("GalleryUI_ToUser" to "wxid_a")["send_raw_img"])
        assertNull("other pages use the album too", scope.open("GalleryUI_ToUser" to "")["send_raw_img"])
        assertEquals(true, scope.call(starts, receiver = PickerArguments()) { false })
    }

    @Test fun onlyChatsMayChooseMore() {
        val scope = FakeScope(mapOf(MediaQueries.OpenAlbum to create, MediaQueries.OpenPicker to create)).install(NoCountLimit)
        assertEquals(99, scope.open("GalleryUI_ToUser" to "wxid_a", "max_select_count" to 9)["max_select_count"])
        assertEquals("one is meant", 1, scope.open("GalleryUI_ToUser" to "wxid_a", "max_select_count" to 1)["max_select_count"])
        assertEquals(9, scope.open("max_select_count" to 9)["max_select_count"])
        val chat = "local_media_picker_feature_provider" to "a.ChattingLocalMediaPickerFeatureProvider"
        val count = "local_media_picker_max_select_count"
        assertEquals(99, scope.open(chat, count to 9)[count])
        assertEquals(9, scope.open("local_media_picker_feature_provider" to "a.Other", count to 9)[count])
    }

    data class State(private val mediaGroupVisible: Boolean, val isOn: Boolean) {
        companion object {
            @Suppress("UNUSED_PARAMETER", "LongParameterList")
            @JvmStatic fun change(
                old: State, chosen: Any?, keys: Any?, original: Boolean, count: Int, isOffered: Boolean, isOn: Boolean,
                a: Any?, b: Any?, c: Any?, d: Any?, e: Long, staying: Int, none: Any?,
            ) = State(if (staying and 16 == 0) isOffered else old.mediaGroupVisible, if (staying and 32 == 0) isOn else old.isOn)
        }
    }

    @Test fun aGroupIsOnUntilTheUserTurnsItOff() {
        val change = State::class.java.declaredMethods.single { it.name == "change" }
        val scope = FakeScope(mapOf(MediaQueries.ChangePicker to change)).install(SendAsGroup)
        fun next(old: State, isOffered: Boolean, isOn: Boolean, staying: Int) =
            scope.call(change, old, null, null, false, 0, isOffered, isOn, null, null, null, null, 0L, staying, null) { change.invoke(null, *it) } as State
        val offered = next(State(false, isOn = false), isOffered = true, isOn = false, staying = 0)
        assertEquals(State(true, isOn = true), offered)
        val off = next(offered, isOffered = false, isOn = false, staying = 16)
        assertEquals(State(true, isOn = false), off)
        assertEquals("a fourth picture", off, next(off, isOffered = true, isOn = false, staying = 0))
        assertEquals("what does not change is no offer", State(false, isOn = false), next(State(false, isOn = false), isOffered = true, isOn = true, staying = 48))
        assertEquals(State(false, isOn = false), next(offered, isOffered = false, isOn = false, staying = 0))
    }

    class Gallery : Activity(), View.OnClickListener {
        private val picture = Seen()
        private val messages = Messages()
        var message: TableMessage? by messages::shown
        val tapped = ArrayList<View?>()
        fun offer() = Unit
        override fun onClick(view: View?) = Unit.also { tapped += view }
        fun hide() = Unit.also { picture.seen = false }

        private class Seen : Button(null) {
            var seen = true
            override fun getVisibility() = if (seen) VISIBLE else GONE
            override fun isEnabled() = true
        }
    }

    class Messages {
        var shown: TableMessage? = null
        fun current(): TableMessage? = shown
    }

    @Test fun tapsTheButtonOnceForEachMessage() {
        val offer = Gallery::class.java.getDeclaredMethod("offer")
        val unused = Gallery::class.java.getDeclaredMethod("hide")
        val button = Gallery::class.java.declaredFields.single { Button::class.java.isAssignableFrom(it.type) }
        val scope = FakeScope(
            mapOf(
                MediaQueries.OfferPicture to offer, MediaQueries.PictureButton to button, MediaQueries.OfferVideo to unused, MediaQueries.VideoButton to button,
                MediaQueries.ShownMessage to Messages::class.java.getDeclaredMethod("current"),
            ),
        ).install(ViewOriginals)
        val page = Gallery().apply { message = TableMessage(3, field_msgId = 1) }
        fun offered() = repeat(2) { scope.call(offer, receiver = page) }.also { scope.runPosted() }
        offered()
        offered()
        assertEquals(1, page.tapped.size)
        page.message = TableMessage(3, field_msgId = 2)
        offered()
        assertEquals(2, page.tapped.size)
        scope.call(unused, receiver = page)
        page.message = TableMessage(3, field_msgId = 3)
        scope.runPosted()
        assertEquals("videos are off", 2, page.tapped.size)
        scope.call(offer, receiver = page)
        page.hide()
        scope.runPosted()
        assertEquals("the button has gone", 2, page.tapped.size)
    }

    @Test fun theVoiceHasTheChosenLength() {
        val finish = Recorder::class.java.getDeclaredMethod("finish", String::class.java, Int::class.java)
        val scope = FakeScope(mapOf(MessageSendQueries.FinishVoice to finish)).install(VoiceDuration)
        scope.values[VoiceDuration.seconds] = 42
        var length = 0
        scope.call(finish, "name", 1_500) { length = it[1] as Int; true }
        assertEquals(42_000, length)
    }

    @Suppress("UNUSED_PARAMETER")
    class Recorder {
        fun finish(name: String, lengthMs: Int) = Unit
    }

    class Sticker(private val md5: String, private val name: String) {
        fun getMd5() = md5
        fun getName() = name
    }

    class Place(@JvmField val sticker: Sticker)

    class Panel {
        val sent = ArrayList<String>()
        private var next = 0
        lateinit var thrown: (Sticker) -> Sticker

        @Suppress("UNUSED_PARAMETER")
        fun tap(view: View?, context: Any?, index: Int, place: Any) = Unit.also { sent += thrown((place as Place).sticker).getName() }

        fun throwOnce(game: Sticker): Sticker = Sticker(game.getMd5(), "dice_${next++ % 6 + 1}.png")
    }

    @Test fun theDiceShowTheChosenFace() {
        val tap = Panel::class.java.getDeclaredMethod("tap", View::class.java, Any::class.java, Int::class.java, Any::class.java)
        val throwing = Panel::class.java.getDeclaredMethod("throwOnce", Sticker::class.java)
        val scope = FakeScope(
            mapOf(
                StickerQueries.Tap to tap, StickerQueries.Throw to throwing,
                StickerQueries.Md5 to Sticker::class.java.getDeclaredMethod("getMd5"), StickerQueries.Name to Sticker::class.java.getDeclaredMethod("getName"),
            ),
        ).install(ChooseGameResult)
        scope.showsDialogs = true
        val panel = Panel().apply { thrown = { game -> scope.call(throwing, game, receiver = this) { throwOnce(it[0] as Sticker) } as Sticker } }
        val dice = Place(Sticker("08f223fa83f1ca34e143d1e580252c7c", "dice"))
        fun press(place: Place) = scope.call(tap, null, null, 0, place, receiver = panel) { panel.tap(null, null, 0, it[3]!!) }
        press(dice)
        assertEquals("nothing goes out before the choice", emptyList<String>(), panel.sent)
        scope.dialogs.single().onItem(4)
        scope.dialogs.single().onItem(1)
        assertEquals(listOf("dice_5.png", "dice_2.png"), panel.sent)
        press(Place(Sticker("another", "x")))
        assertEquals("other stickers go as always", 1, scope.dialogs.size)
        assertEquals(3, panel.sent.size)
        assertEquals(emptyList<Throwable>(), scope.failures)
    }

    @Suppress("UNUSED_PARAMETER")
    class Decoder {
        fun head(handle: Long, bytes: ByteArray, size: Int, into: IntArray): Int = 0
    }

    @Test fun hugeStickersCountAsBroken() {
        val read = Decoder::class.java.getDeclaredMethod("head", Long::class.java, ByteArray::class.java, Int::class.java, IntArray::class.java)
        val scope = FakeScope(mapOf(StickerQueries.ReadHead to read)).install(BlockOddStickers)
        fun answer(width: Int, height: Int): Pair<Any?, List<Int>> {
            val head = IntArray(4)
            val result = scope.call(read, 1L, ByteArray(0), 0, head) { intArrayOf(8, width, height, 40).copyInto(head); 0 }
            return result to head.toList()
        }
        assertEquals(0 to listOf(8, 240, 240, 40), answer(240, 240))
        assertEquals(-903 to listOf(8, 0, 0, 40), answer(30_000, 30_000))
        assertEquals("the product of the sides is no int any more", -903, answer(1 shl 16, 1 shl 16).first)
    }

    @Suppress("UNUSED_PARAMETER")
    class Table {
        fun insert(message: TableMessage): Long = 1
        fun update(id: Long, message: TableMessage, tell: Boolean): Int = 1
    }

    object Loader {
        val loaded = ArrayList<Long>()

        @JvmStatic fun load(unused: Any?, message: TableMessage) = Unit.also { loaded += message.field_msgId }
    }

    @Test fun loadsDocumentsWithinTheLimits() {
        val (insert, update) = listOf("insert", "update").map { name -> Table::class.java.declaredMethods.single { it.name == name } }
        val load = Loader::class.java.getDeclaredMethod("load", Any::class.java, TableMessage::class.java)
        val scope = FakeScope(mapOf(MessageQueries.Insert to insert, MessageQueries.Update to update, MediaQueries.LoadDocument to load))
        var isMetered = false
        with(AutoCache) { scope.installWith { isMetered } }
        fun message(id: Long, kind: Int = 6, size: Long = 1_000, age: Long = 0, own: Int = 0) = TableMessage(
            StoredMessage.FILE, "<msg><appmsg><type>$kind</type><appattach><totallen>$size</totallen></appattach></appmsg></msg>",
            field_isSend = own, field_msgId = id, field_createTime = System.currentTimeMillis() - age,
        )
        fun arrives(message: TableMessage) = scope.call(insert, message) { 1L }
        arrives(message(1))
        scope.call(update, 1L, message(1), true) { 1 }
        arrives(message(2, size = 30L shl 20))
        arrives(message(3, age = 3_600_000))
        arrives(message(4, own = 1))
        arrives(message(5, kind = 74))
        scope.call(update, 5L, message(5), true) { 1 }
        isMetered = true
        arrives(message(6))
        scope.values[AutoCache.metered] = true
        arrives(message(7))
        assertEquals(listOf(1L, 5L, 7L), Loader.loaded)
        assertEquals(emptyList<Throwable>(), scope.failures)
    }

    @Test fun voicesSayWhetherTheyWereHeard() {
        fun voice(content: String) = StoredMessage(TableMessage(StoredMessage.VOICE, content)).voice?.let { it.lengthMs to it.isHeard }
        assertEquals(2_340 to false, voice("wxid_a:2340:0\n"))
        assertEquals(2_340 to true, voice("wxid_a:2340:1:\n"))
        assertEquals("not loaded yet", 0 to false, voice("wxid_a:0:0\n"))
        assertNull(voice(""))
        assertNull(StoredMessage(TableMessage(1, "a:1:0")).voice)
    }
}
