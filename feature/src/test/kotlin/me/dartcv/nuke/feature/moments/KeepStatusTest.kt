package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.query.defs.StatusQueries
import org.junit.Assert.assertEquals
import org.junit.Test

@Suppress("unused", "UNUSED_PARAMETER")
class KeepStatusTest {
    @Suppress("EnumEntryName")
    enum class Action { StatusXmlUpdateExtInfo, StatusXmlDelete }

    class Status {
        @JvmField var id: String? = null
        @JvmField var user: String? = null
        fun parseFrom(bytes: ByteArray): Any = apply { if (bytes.isNotEmpty() && bytes[0].toInt() == 2 * 8 + 2) user = "" }
    }

    class Notice {
        @JvmField var isNew = false
        @JvmField var action: Action? = null
        @JvmField var status: Status? = null
        fun parseFrom(bytes: ByteArray): Any = apply { if (bytes.isNotEmpty() && bytes[0].toInt() == 5 * 8 + 2) status = Status() }
    }

    private object Host {
        @JvmStatic fun apply(texts: Map<String, String>) = Unit
        @JvmStatic fun applyParsed(notice: Notice?) = Unit
        @JvmStatic fun self(): String = "wxid_me"
    }

    private fun method(name: String) = Host::class.java.declaredMethods.single { it.name == name }

    private val scope = FakeScope(
        mapOf(
            StatusQueries.ApplyNotice to method("apply"), StatusQueries.ApplyParsedNotice to method("applyParsed"), MomentsQueries.OwnId to method("self"),
        ),
    ).install(KeepStatus)

    private fun reaches(name: String, argument: Any?): Boolean {
        var isReached = false
        scope.call(method(name), argument) { isReached = true }
        return isReached
    }

    @Test
    fun onlyTheEndOfAFriendsStatusIsDropped() {
        fun notice(user: String, vararg texts: Pair<String, String>) =
            reaches("apply", (texts.toMap() + ("UserName" to user)).mapKeys { ".sysmsg.modtextstatus.${it.key}" })
        val both = arrayOf("TextStatusID" to "1", "TextStatusExtInfo" to "AA==")
        assertEquals(listOf(true, false, false, true), listOf(notice("a", *both), notice("a", both[0]), notice("a"), notice("wxid_me")))
    }

    @Test
    fun soItIsWithWhatTheLibraryRead() {
        fun notice(what: Action, whose: String?) = reaches("applyParsed", Notice().apply { action = what; status = Status().apply { user = whose } })
        assertEquals(
            listOf(true, false, true, true, true),
            listOf(
                notice(Action.StatusXmlUpdateExtInfo, "a"), notice(Action.StatusXmlDelete, "a"), notice(Action.StatusXmlDelete, "wxid_me"),
                notice(Action.StatusXmlDelete, null), reaches("applyParsed", null),
            ),
        )
    }
}
