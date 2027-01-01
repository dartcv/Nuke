package me.dartcv.nuke.host.reflect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HostProxyTest {
    interface Listener {
        fun told(text: String?): Boolean
        fun count(): Long
        fun done()
        fun unit(): Unit?
    }

    @Test fun callsReachTheCallbackAndObjectMethodsDoNot() {
        val calls = mutableListOf<String>()
        val made = HostProxy.create(Listener::class.java) { method, arguments -> null.also { calls += "${method.name}${arguments.asList()}" } } as Listener
        assertFalse(made.told("a"))
        assertEquals(0L, made.count())
        made.done()
        assertEquals(Unit, made.unit())
        assertEquals(listOf("told[a]", "count[]", "done[]", "unit[]"), calls)
        assertEquals(made, made)
        assertEquals(1, setOf<Any>(made, made).size)
        assertNotEquals(made, HostProxy.create(Listener::class.java) { _, _ -> null })
        assertEquals("NukeListener", made.toString())
        assertEquals(4, calls.size)
    }
}
