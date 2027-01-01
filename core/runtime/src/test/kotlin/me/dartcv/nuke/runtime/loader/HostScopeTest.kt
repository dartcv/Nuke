package me.dartcv.nuke.runtime.loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HostScopeTest {
    private val host = "com.tencent.mm"
    private val scope = HostScope(host, setOf("isolated_process"))

    @Test fun theMainProcessAndItsChildrenAreAccepted() {
        for (process in listOf(host, "$host:push", "$host:appbrand0", "$host:a:b")) assertTrue(process, scope.accepts(host, process))
    }

    @Test fun isolatedAndForeignProcessesAreNot() {
        val wrong = listOf("", "$host:", "$host:isolated_process2", "$host:isolated_process2:a.Service", "${host}2", "$host.lite:push", "push")
        for (process in wrong) assertFalse(process, scope.accepts(process))
        assertFalse("another package may name its process so", scope.accepts("com.example", host))
    }

    @Test fun childNames() {
        assertEquals("push", scope.childName("$host:push"))
        for (process in listOf(host, "$host:", "${host}2:push")) assertNull(process, scope.childName(process))
    }

    @Test fun aBlankPrefixWouldExcludeEverything() {
        assertThrows(IllegalArgumentException::class.java) { HostScope(host, setOf("")) }
        assertThrows(IllegalArgumentException::class.java) { HostScope(" ", emptySet()) }
    }
}
