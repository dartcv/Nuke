package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.LinkedList

@Suppress("unused", "UNUSED_PARAMETER", "PropertyName")
class FakeLikesTest {
    /** The fields of a message in the order of the wire; only what fits into one byte. */
    private companion object {
        fun fields(bytes: ByteArray, onField: (number: Int, value: Any) -> Unit) {
            var at = 0
            while (at < bytes.size) {
                val key = bytes[at].toInt()
                val value = bytes[at + 1]
                at += 2
                if (key and 7 == 0) onField(key shr 3, value.toInt())
                else onField(key shr 3, bytes.copyOfRange(at, at + value).also { at += value })
            }
        }
    }

    class Like {
        @JvmField var who: String? = null
        @JvmField var kind = 0
        fun parseFrom(bytes: ByteArray): Any = apply {
            fields(bytes) { number, value -> if (number == 1) who = (value as ByteArray).decodeToString() else if (number == 4) kind = value as Int }
        }
    }

    class State {
        @JvmField var LikeUserList = LinkedList<Like>()
        fun parseFrom(bytes: ByteArray): Any = apply {
            LikeUserList.clear()
            fields(bytes) { number, value -> if (number == 9) LikeUserList += Like().apply { parseFrom(value as ByteArray) } }
        }
        fun toByteArray(): ByteArray = LikeUserList.fold(ByteArray(0)) { all, like ->
            val who = checkNotNull(like.who).toByteArray()
            all + byteArrayOf(74, (who.size + 4).toByte(), 10, who.size.toByte()) + who + byteArrayOf(32, like.kind.toByte())
        }
        fun shown() = LikeUserList.map { it.who to it.kind }
    }

    private class Item(private val row: HostRow) {
        fun isSame(other: Any?): Boolean = true
    }

    private class Page(private val post: HostPost) {
        fun post(unused: Boolean): HostPost = post
        fun draw(likes: List<Any?>, noComments: Boolean): Boolean = true
    }

    private object Host {
        val updated = ArrayList<Long>()
        fun get(id: Long): HostPost = HostPost(id)
        fun update(id: Long, post: HostPost): Int = 1.also { updated += id }
        @JvmStatic fun storage(): Any = this
        @JvmStatic fun namesOfLikes(): Any? = null
        @JvmStatic fun state(row: Any?): State = State()
    }

    private fun method(type: Class<*>, name: String) = type.declaredMethods.single { it.name == name }

    private val menu = PostMenuStandIn()
    private val likesOfRow = method(Host::class.java, "namesOfLikes")
    private val stateOfRow = method(Host::class.java, "state")
    private val isSameRow = method(Item::class.java, "isSame")
    private val drawLikes = method(Page::class.java, "draw")
    private val scope = FakeScope(
        menu.results + mapOf(
            MomentsQueries.LikesOfRow to likesOfRow, MomentsQueries.StateOfRow to stateOfRow, MomentsQueries.IsSameRow to isSameRow,
            MomentsQueries.LikesOfPage to drawLikes, MomentsQueries.OfPage to method(Page::class.java, "post"),
            MomentsQueries.Get to method(Host::class.java, "get"), MomentsQueries.Update to method(Host::class.java, "update"),
            MomentsActionQueries.Storage to method(Host::class.java, "storage"),
        ),
    ).apply { showsDialogs = true }.install(FakeLikes)

    private val row = HostRow(HostPost(5))
    private val real = State().apply { LikeUserList += Like().apply { who = "wxid_b"; kind = 1 } }

    private fun state(from: HostRow = row) = scope.call(stateOfRow, null, receiver = from) { real } as State
    private fun whileDrawing(): State {
        lateinit var seen: State
        scope.call(likesOfRow) { seen = state() }
        return seen
    }
    private fun give(vararg people: String) {
        menu.open(scope, HostPost(5))
        menu.tap(scope, R.string.menu_fake_likes)
        scope.dialogs.last().answer(null, listOf(0))
        scope.dialogs.last().answer(1, emptyList(), picked = people.toList())
    }

    @Test
    fun theyAreThereOnlyWhileWeChatDraws() {
        assertSame(real, whileDrawing())
        give("wxid_b", "wxid_c")
        assertEquals("who liked it already is there once", listOf("wxid_b" to 1, "wxid_c" to 1), whileDrawing().shown())
        assertSame("WeChat stores this one", real, state())
        assertEquals(listOf("wxid_b" to 1), real.shown())
        val page = Page(HostPost(5))
        val drawn = scope.call(drawLikes, real.LikeUserList, false, receiver = page) { it[0] } as List<*>
        assertEquals(listOf("wxid_b", "wxid_c"), drawn.map { (it as Like).who })
        assertEquals(1, (scope.call(drawLikes, real.LikeUserList, false, receiver = Page(HostPost(6))) { it[0] } as List<*>).size)
    }

    @Test
    fun aChangeDrawsTheRowOnceAndCanBeTakenBack() {
        fun isSame() = scope.call(isSameRow, null, receiver = Item(row)) { true }
        assertEquals(true, isSame())
        Host.updated.clear()
        give("wxid_c")
        assertEquals(listOf(5L), Host.updated)
        assertEquals(listOf(false, true), listOf(isSame(), isSame()))
        menu.open(scope, HostPost(5))
        menu.tap(scope, R.string.menu_fake_likes)
        scope.dialogs.last().answer(null, listOf(2))
        assertSame(real, whileDrawing())
        assertEquals(false, isSame())
    }
}
