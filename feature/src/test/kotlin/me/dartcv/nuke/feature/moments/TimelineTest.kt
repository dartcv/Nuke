package me.dartcv.nuke.feature.moments

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MomentsPlayerQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

/** The features that change how the timeline and the players of Moments behave. */
@Suppress("unused", "UNUSED_PARAMETER")
internal class TimelineTest {
    /** Android's own is an empty stub in a unit test. */
    class SeenView : View(null) {
        var seen = VISIBLE
        var onTap: OnClickListener? = null
        override fun setVisibility(visibility: Int) {
            seen = visibility
        }
        override fun getVisibility() = seen
        override fun setOnClickListener(listener: OnClickListener?) {
            onTap = listener
        }
        override fun hasOnClickListeners() = onTap != null
    }

    class SeenLine : LinearLayout(null) {
        var seen = GONE
        override fun setVisibility(visibility: Int) {
            seen = visibility
        }
    }

    class Player(@JvmField val controls: View)

    class TapListener(private val player: Player) {
        fun tap(event: Any?): Boolean = true
    }

    class PageTapListener {
        fun tap(event: Any?): Boolean = true
    }

    class Header(private val line: SeenLine, private val text: TextView) {
        fun line(): LinearLayout = line
        fun text(): TextView = text
    }

    class HideWork(private val header: Header) {
        fun run(result: Any?): Any? = null
    }

    object Flags {
        @JvmStatic fun value(name: String, fallback: String, a: Boolean, b: Boolean): String = fallback
    }

    object Album {
        /** Reads what the condition lets through. */
        @JvmStatic fun read(a: Boolean, author: String, most: Int, isOwn: Boolean, from: String, b: Int, c: Int): Any? = null
        @JvmStatic fun condition(author: String, isOwn: Boolean): String = ""
    }

    class Holder(@JvmField val itemView: View)
    class RowItem(private val post: HostRow)
    object Rows {
        @JvmStatic fun bind(item: Any?, holder: Holder?, row: RowItem?, place: Int, all: Boolean, work: Any?): Any? = null
    }

    private fun method(type: Class<*>, name: String) = type.declaredMethods.single { it.name == name }

    @Test
    fun aTapTogglesTheButtonsOfThePlayer() {
        val tap = method(TapListener::class.java, "tap")
        val pageTap = method(PageTapListener::class.java, "tap")
        val scope = FakeScope(
            mapOf(
                MomentsPlayerQueries.Tap to tap, MomentsPlayerQueries.PageTap to pageTap,
                MomentsPlayerQueries.Controls to Player::class.java.getField("controls"),
            ),
        ).install(KeepPlayer)
        val controls = SeenView()
        val seen = List(2) {
            assertEquals(true, scope.call(tap, null, receiver = TapListener(Player(controls))) { error("closed") })
            controls.seen
        }
        assertEquals(listOf(View.INVISIBLE, View.VISIBLE), seen)
        assertEquals(true, scope.call(pageTap, null, receiver = PageTapListener()) { error("closed") })
    }

    @Test
    fun theEntryStaysUntilTheFeatureEnds() {
        val hide = method(HideWork::class.java, "run")
        val scope = FakeScope(
            mapOf(
                MomentsQueries.HideInteractions to hide, MomentsQueries.Interactions to method(Header::class.java, "line"),
                MomentsQueries.InteractionsText to method(Header::class.java, "text"),
            ),
        ).install(InteractionEntry)
        val line = SeenLine()
        scope.call(hide, null, receiver = HideWork(Header(line, TextView(null)))) { line.visibility = View.GONE }
        assertEquals(View.VISIBLE, line.seen)
    }

    @Test
    fun onlyTheSwitchForFoldedPostsChanges() {
        val value = method(Flags::class.java, "value")
        val scope = FakeScope(mapOf(SystemQueries.FlagValue to value)).install(NoFolding)
        assertEquals("1", scope.call(value, "clicfg_sns_ws_un_fold_total_switch", "0", false, false) { it[1] })
        assertEquals("0", scope.call(value, "clicfg_other", "0", false, false) { it[1] })
    }

    @Test
    fun onlyAFriendsAlbumShowsAllThatIsThere() {
        val read = method(Album::class.java, "read")
        val condition = method(Album::class.java, "condition")
        val scope = FakeScope(mapOf(MomentsQueries.ReadAlbum to read, MomentsQueries.AlbumCondition to condition)).install(Search)
        val listed = " WHERE SnsInfo.userName=\"a\" AND  (sourceType in (8,10)) "
        fun where() = scope.call(condition, "a", false) { listed }
        fun read(isOwn: Boolean) = scope.call(read, false, "a", 10, isOwn, "00012", 0, 0) { "${where()}|${it[4]}" }
        assertEquals(" WHERE SnsInfo.userName=\"a\"|", read(isOwn = false))
        assertEquals("$listed|00012", read(isOwn = true))
        assertEquals("what WeChat asks the server for depends on it", listed, where())
    }

    @Test
    fun aRowListensUnlessWeChatDoes() {
        val bind = method(Rows::class.java, "bind")
        val scope = FakeScope(mapOf(MomentsQueries.BindRow to bind, MomentsQueries.OfRow to method(HostRow::class.java, "toStored"))).install(TapDetails)
        val row = RowItem(HostRow(HostPost()))
        val own = SeenView()
        repeat(2) { scope.call(bind, null, Holder(own), row, 0, false, null) }
        assertEquals(true, own.hasOnClickListeners())
        val taken = View.OnClickListener { }
        val other = SeenView().apply { setOnClickListener(taken) }
        scope.call(bind, null, Holder(other), row, 1, false, null)
        assertEquals(taken, other.onTap)
        scope.call(bind, null, null, null, 0, false, null)
    }
}
