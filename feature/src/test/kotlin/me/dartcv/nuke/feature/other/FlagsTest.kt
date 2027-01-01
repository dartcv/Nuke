package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class FlagsTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Host {
        fun flag(name: String?, default: String?, report: Boolean, log: Boolean): String? = default
    }

    private val flag = Host::class.java.declaredMethods.single { it.name == "flag" }
    private val scope = FakeScope(mapOf(SystemQueries.FlagValue to flag)).apply { showsDialogs = true }.install(Flags)

    private fun ask(name: String?) = scope.call(flag, name, "0", true, true, receiver = Host()) { it[1] }

    @Test fun chosenValuesTakeThePlaceOfWeChats() {
        scope.change(Flags.values, listOf(" clicfg_a = 1 ", "clicfg_b=x=y", "nothing", "=1"))
        assertEquals(listOf("1", "x=y", "0", "0"), listOf("clicfg_a", "clicfg_b", "clicfg_c", null).map(::ask))
        scope.change(Flags.values, emptyList())
        assertEquals("0", ask("clicfg_a"))
    }

    @Test fun theListShowsWhatWeChatWouldHave() {
        scope.change(Flags.values, listOf("clicfg_b=1"))
        listOf("clicfg_b", "clicfg_a").forEach(::ask)
        scope.tap(Flags.show)
        assertEquals(listOf("clicfg_a 0", "clicfg_b 0"), scope.dialogs.single().sections.single().rows.map { "${it.label} ${it.value}" })
    }
}
