package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.annotation.ProcessKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessKindsTest {
    private fun kinds(vararg children: String) = children.map { HOST_SCOPE.kindOf(HOST_SCOPE.packageName + it) }.distinct()

    @Test fun kindsOfProcesses() {
        assertEquals(listOf(ProcessKind.MAIN), kinds(""))
        assertEquals(listOf(ProcessKind.MINI_APP), kinds(":appbrand0", ":appbrand12"))
        assertEquals(listOf(ProcessKind.OTHER), kinds(":push", ":tools", ":appbrand", ":appbrandX", ":appbrand0:a"))
        assertEquals(listOf<ProcessKind?>(null), kinds(":", ":isolated_process2", ":xweb_sandboxed_process_0", ":xweb_sandboxed_process_ex_0", "2", ".lite"))
    }
}
