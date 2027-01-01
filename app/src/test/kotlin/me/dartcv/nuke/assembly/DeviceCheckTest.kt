package me.dartcv.nuke.assembly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DeviceCheckTest {
    private fun report(vararg lines: String) = DeviceCheck.report(lines.joinToString("\n", postfix = "\n"))

    private fun verdict(vararg levels: String) = report(*levels.map { "check\tid\t$it\tx" }.toTypedArray())["verdict"]

    private fun Map<String, Any?>.rows(key: String) = (this[key] as List<*>).map { (it as Map<*, *>).values.toList() }

    @Test fun checksComeWithTheWorstFirst() {
        val report = report("check\ta\tok\tfine", "check\tb\tunknown\t", "check\tc\tinfo\tsu found", "check\td\talert\ttraced", "check\te\twarn\t", "check\tf\tinfo\t")
        assertEquals(listOf("d", "e", "c", "f", "b", "a"), report.rows("checks").map { it[0] })
        assertEquals(listOf("d", "ALERT", "traced"), report.rows("checks").first())
    }

    @Test fun flagsComeWithTheHardOnesFirst() {
        val report = report("check\ta\tok\t", "flag\tSU_BINARY\tenv\t0", "flag\tFRIDA\thard\t1", "flag\tWX_MAPPING\tweak\t1")
        assertEquals(listOf(listOf("FRIDA", "HARD", true), listOf("WX_MAPPING", "WEAK", true), listOf("SU_BINARY", "ENV", false)), report.rows("flags"))
    }

    @Test fun brokenLinesAreLeftOutAndNewWordsRead() {
        val report = report("check\tshort\tok", "", "check\t\tok\tno id", "check\tnew\tcritical\ta\tb", "other\ta\tb\tc", "flag\tNEW\tpurple\t0", "flag\tSHORT\thard")
        assertEquals(listOf(listOf("new", "UNKNOWN", "a\tb")), report.rows("checks"))
        assertEquals(listOf(listOf("NEW", "NOTE", false)), report.rows("flags"))
    }

    @Test fun theWorstFindingDecides() {
        assertEquals("ALERT", verdict("ok", "warn", "alert", "unknown"))
        assertEquals("CAUTION", verdict("ok", "info", "warn"))
        // Root and the like are common among users of the module.
        assertEquals("TRUSTED", verdict("ok", "info", "unknown"))
        assertEquals("UNKNOWN", verdict("unknown", "unknown"))
    }

    @Test fun aTrippedFlagIsAnAlertToo() {
        assertEquals("ALERT", report("check\ta\tok\t", "flag\tFRIDA\thard\t1")["verdict"])
        assertEquals("TRUSTED", report("check\ta\tok\t", "flag\tSU_BINARY\tenv\t0")["verdict"])
    }

    @Test fun aRunWithoutAnyCheckIsAnError() {
        for (text in listOf(null, "", "garbage\n", "flag\tFRIDA\thard\t1\n")) assertThrows(IllegalStateException::class.java) { DeviceCheck.report(text) }
    }
}
