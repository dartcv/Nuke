package me.dartcv.nuke.host.reflect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MembersTest {
    interface Named {
        fun label(): Any = "default"
    }

    open class Base {
        private var hidden = 7
        private fun secret() = "base"
        open fun id(): Any = "base"
    }

    class Child : Base(), Named {
        @JvmField val open: String? = null
        override fun id(): String = "child"
        fun id(prefix: String) = prefix
        fun add(a: Long, b: Int) = a + b
        fun add(a: String, b: Int?) = "$a$b"
        fun fails(): Unit = throw IllegalStateException("host")
    }

    private val child = Child()

    @Test fun findsPrivateInheritedAndOverriddenMembers() {
        assertEquals("base", Members.call(child, "secret"))
        assertEquals("child", Members.call(child, "id"))
        assertEquals("default", Members.call(child, "label"))
        assertEquals(7, Members.fieldOrNull(child, "hidden"))
        repeat(2) { assertEquals("remembered", "child", Members.call(child, "id")) }
    }

    @Test fun aMethodThatIsAtHandIsCalledToo() {
        assertEquals("base", Members.invoke(Base::class.java.getDeclaredMethod("secret"), child))
        val fails = Child::class.java.getDeclaredMethod("fails")
        assertEquals("host", assertThrows(IllegalStateException::class.java) { Members.invoke(fails, child) }.message)
    }

    @Test fun argumentsChooseTheMethod() {
        assertEquals("x", Members.call(child, "id", "x"))
        assertEquals(3L, Members.call(child, "add", 1L, 2))
        assertEquals("anull", Members.call(child, "add", "a", null))
        assertThrows(NoSuchMethodException::class.java) { Members.call(child, "add", 1L, null) }
    }

    @Test fun missingMembers() {
        assertEquals("${Child::class.java.name}.none with 0 arguments", assertThrows(NoSuchMethodException::class.java) { Members.call(child, "none") }.message)
        assertNull(Members.fieldOrNull(child, "none"))
        assertNull(Members.fieldOrNull(child, "open"))
    }

    @Test fun theHostsOwnErrorComesThrough() {
        assertEquals("host", assertThrows(IllegalStateException::class.java) { Members.call(child, "fails") }.message)
    }

    private open class Row(@Suppress("unused") private var count: Int)
    private class Record : Row(1)

    @Test fun setsFields() {
        val record = Record()
        Members.set(record, "count", 2)
        assertEquals(2, Members.fieldOrNull(record, "count"))
        assertThrows(NoSuchFieldException::class.java) { Members.set(record, "none", 2) }
    }
}
