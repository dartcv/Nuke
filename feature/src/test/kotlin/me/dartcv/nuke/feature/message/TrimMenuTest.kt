package me.dartcv.nuke.feature.message

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageMenuQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class TrimMenuTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results).apply { showsDialogs = true }

    private fun install() = with(scope) {
        with(TrimMenu) { install() }
        addToMessageMenu(R.string.menu_save, "download", { true }) { }
        addToMessageMenu(R.string.menu_repeat, "refresh", { it.type == 1 }) { }
    }

    @Test fun leavesOutWhatIsChosen() {
        menu.own = listOf(102, 111, 142, 100)
        install()
        scope.values[TrimMenu.hidden] = setOf(TrimMenu.Item.FORWARD, TrimMenu.Item.DELETE)
        assertEquals(listOf(102, R.string.menu_save, R.string.menu_repeat), menu.open(scope, TableMessage()).sortedBy { if (it == R.string.menu_repeat) Int.MAX_VALUE else it })
    }

    @Test fun putsTheModulesItemsBehindOne() {
        menu.own = listOf(102)
        install()
        scope.values[TrimMenu.together] = true
        assertEquals("one alone stays", listOf(102, R.string.menu_save), menu.open(scope, TableMessage(3)))
        assertEquals(listOf(102, R.string.menu_more), menu.open(scope, TableMessage(1)))
        menu.tap(scope, R.string.menu_more)
        val dialog = scope.dialogs.single()
        assertEquals(2, dialog.items.size)
        for (place in dialog.items.indices) dialog.answer(null, listOf(place))
        assertEquals("tapped as if they stood in the menu", setOf(R.string.menu_save, R.string.menu_repeat), menu.listener.selected.toSet())
    }
}
