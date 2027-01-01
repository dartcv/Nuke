package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoPageTest {
    private val scope = FakeScope(InfoPages.results())
    private val tapped = ArrayList<InfoRow>()

    private fun show(page: FakePage, vararg keys: String) = FakeRows(page).apply { fill(*keys) }.also(::refresh)
    private fun refresh(rows: FakeRows) = Unit.also { scope.call(InfoPages.refresh, receiver = rows) }
    private fun install(value: (InfoPage) -> String? = { it.id }) = scope.addToInfoPage(1, value) { tapped += it }

    @Test
    fun `puts a row behind the last one about a person or a group`() {
        install()
        val person = show(InfoPages.person("wxid_a", "1@chatroom"), "contact_profile_source", "contact_info_invite_source", "line1")
        assertEquals(listOf("contact_profile_source", "contact_info_invite_source", "nuke_1", "line1"), person.all.map { it.key })
        assertEquals("#1" to "wxid_a", person.all[2].title to person.all[2].c())
        val group = show(InfoPages.group("1@chatroom"), "room_join_time", "room_report_it")
        assertEquals(listOf("room_join_time", "nuke_1", "room_report_it"), group.all.map { it.key })
        assertTrue(scope.failures.isEmpty())
    }

    @Test
    fun `finds the place when the rows above are hidden`() {
        install()
        val rows = FakeRows(InfoPages.person("wxid_a")).apply {
            fill("contact_profile_source", "contact_info_invite_source", "line1")
            hide("contact_profile_source")
            hide("contact_info_invite_source")
        }
        refresh(rows)
        assertEquals(2, rows.all.indexOfFirst { it.key == "nuke_1" })
    }

    @Test
    fun `adds the row once, and again when WeChat fills the page anew`() {
        install()
        val rows = show(InfoPages.person("wxid_a"), "contact_info_invite_source")
        refresh(rows)
        assertEquals(2, rows.all.size)
        rows.fill("contact_info_invite_source")
        refresh(rows)
        assertEquals(2, rows.all.size)
    }

    @Test
    fun `leaves other pages and those without a value alone`() {
        install { page -> page.id.takeIf { page.isGroup } }
        assertEquals(1, show(InfoPages.person("wxid_a"), "contact_info_invite_source").all.size)
        assertEquals(1, show(InfoPages.group("1@chatroom"), "room_name").all.size)
        assertEquals(1, show(FakePage(emptyMap()), "room_join_time").all.size)
        assertEquals(1, show(InfoPages.person(""), "contact_info_invite_source").all.size)
        assertTrue(scope.failures.isEmpty())
    }

    @Test
    fun `takes only the taps on its own row`() {
        install()
        val rows = show(InfoPages.person("wxid_a", "1@chatroom"), "contact_info_invite_source")
        assertFalse(InfoPages.tap(scope, rows, rows.all[0]))
        assertTrue(InfoPages.tap(scope, rows, rows.all[1]))
        val row = tapped.single()
        assertEquals("1@chatroom", row.page.group)
        row.show("new")
        assertEquals("new", rows.all[1].c())
        assertEquals("#1", rows.all[1].title)
    }
}
