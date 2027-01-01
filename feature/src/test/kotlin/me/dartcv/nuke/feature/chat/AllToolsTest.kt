package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class AllToolsTest {
    class Switch(@JvmField var on: Boolean)

    class Switches {
        @JvmField val call = Switch(true)
        @JvmField val money = Switch(false)
        @JvmField val more = ArrayList<String>()
    }

    class Panel {
        @JvmField val switches = Switches()
        fun list() = Unit
        fun state() = switches.call.on to switches.money.on
    }

    private val list = Panel::class.java.getDeclaredMethod("list")
    private val scope = FakeScope(
        mapOf(ChatInputQueries.ListTools to list, ChatInputQueries.ToolSwitches to Panel::class.java.getDeclaredField("switches")),
    ).install(AllTools)

    @Test fun everyToolIsOnWhileTheListIsMade() {
        val panel = Panel()
        var during: Any? = null
        scope.call(list, receiver = panel) { during = panel.state() }
        assertEquals(true to true, during)
        assertEquals(true to false, panel.state())
    }
}
