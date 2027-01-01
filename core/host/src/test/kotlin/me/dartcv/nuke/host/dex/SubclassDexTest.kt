package me.dartcv.nuke.host.dex

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SubclassDexTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    abstract class Parent(number: Int, big: Long, text: String?) {
        abstract fun handle(context: Any?, done: Runnable?)
        protected abstract fun check(context: List<*>?): Boolean
        open fun name(parts: Array<String>?): String? = null
        open fun number(n: Int) = n
        open fun size(): Int = 0
    }

    private val constructor = listOf(Int::class.javaPrimitiveType!!, Long::class.javaPrimitiveType!!, String::class.java)
    private fun method(name: String) = Parent::class.java.declaredMethods.single { it.name == name }
    private val bytes = SubclassDex("nuke.Made", Parent::class.java, constructor, listOf(method("handle"), method("check"), method("name"))).toByteArray()
    private val dex = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

    /** Offset and length of the table whose length is at [at] in the header. */
    private fun table(at: Int) = dex.getInt(at) to dex.getInt(at + 4)

    private fun string(index: Int): String {
        val at = dex.getInt(dex.getInt(0x3c) + 4 * index)
        // Every name in this test is shorter than 128.
        return String(bytes, at + 1, bytes[at].toInt(), Charsets.UTF_8)
    }

    private fun type(index: Int) = string(dex.getInt(dex.getInt(0x44) + 4 * index))
    private fun u16(at: Int) = dex.getShort(at).toInt() and 0xFFFF

    private fun proto(index: Int): String {
        val at = dex.getInt(0x4c) + 12 * index
        val list = dex.getInt(at + 8)
        val parameters = if (list == 0) emptyList() else (0 until dex.getInt(list)).map { type(u16(list + 4 + 2 * it)) }
        return parameters.joinToString("", "(", ")") + type(dex.getInt(at + 4))
    }

    private fun methods(): List<String> = table(0x58).let { (count, start) ->
        (0 until count).map { start + 8 * it }.map { "${type(u16(it))}.${string(dex.getInt(it + 4))}${proto(u16(it + 2))}" }
    }

    @Test fun theHeaderFitsTheFile() {
        assertEquals("dex\n035\u0000", String(bytes, 0, 8, Charsets.ISO_8859_1))
        assertEquals(bytes.size, dex.getInt(32))
        assertEquals(Adler32().apply { update(bytes, 12, bytes.size - 12) }.value.toInt(), dex.getInt(8))
        assertArrayEquals(MessageDigest.getInstance("SHA-1").digest(bytes.copyOfRange(32, bytes.size)), bytes.copyOfRange(12, 32))
        val (dataSize, dataStart) = table(0x68)
        assertEquals(bytes.size, dataSize + dataStart)
    }

    @Test fun stringsAndTypesAreSortedAndUnique() {
        val strings = (0 until dex.getInt(0x38)).map(::string)
        assertEquals(strings.distinct().sorted(), strings)
        val types = (0 until dex.getInt(0x40)).map(::type)
        assertEquals(types.distinct().sorted(), types)
    }

    @Test fun membersNameTheParentAndTheHandler() {
        val parent = SubclassDex.descriptor(Parent::class.java)
        val handler = "Ljava/lang/reflect/InvocationHandler;"
        assertEquals(
            setOf(
                "$parent.<init>(IJLjava/lang/String;)V", "Lnuke/Made;.<init>(IJLjava/lang/String;$handler)V",
                "Lnuke/Made;.handle(Ljava/lang/Object;Ljava/lang/Runnable;)V", "Lnuke/Made;.check(Ljava/util/List;)Z",
                "Lnuke/Made;.name([Ljava/lang/String;)Ljava/lang/String;", "Ljava/lang/Boolean;.booleanValue()Z",
                "$handler.invoke(Ljava/lang/Object;Ljava/lang/reflect/Method;[Ljava/lang/Object;)Ljava/lang/Object;",
            ),
            methods().toSet(),
        )
        val (_, classes) = table(0x60)
        assertEquals("Lnuke/Made;", type(dex.getInt(classes)))
        assertEquals(parent, type(dex.getInt(classes + 8)))
    }

    @Test fun theMapListsEverySectionInOrder() {
        val map = dex.getInt(0x34)
        val offsets = (0 until dex.getInt(map)).map { dex.getInt(map + 4 + 12 * it + 8) }
        assertEquals(offsets.sorted(), offsets)
        assertEquals(12, offsets.size)
    }

    @Test fun unsupportedMethodsAreRefused() {
        for (name in listOf("number", "size")) {
            assertThrows(name, IllegalArgumentException::class.java) { SubclassDex("nuke.Made", Parent::class.java, constructor, listOf(method(name))) }
        }
        assertThrows(IllegalArgumentException::class.java) { SubclassDex("nuke.Made", Parent::class.java, constructor, emptyList()) }
    }

    /** Android's own reader checks the file, where the SDK is at hand. */
    @Test fun dexdumpAcceptsIt() {
        val dexdump = File(System.getProperty("nuke.dexdump").orEmpty()).takeIf { it.canExecute() } ?: return
        val file = File.createTempFile("subclass", ".dex").apply { writeBytes(bytes) }
        try {
            val process = ProcessBuilder(dexdump.path, "-d", file.path).redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().readText()
            assertEquals(text, 0, process.waitFor())
            val lines = listOf(
                "iput-object v5, v0", "invoke-direct/range {v0, v1, v2, v3, v4}", "aput-object v7, v3, v4", "invoke-interface {v0, v1, v2, v3}",
                "invoke-virtual {v0}, Ljava/lang/Boolean;.booleanValue:()Z",
            )
            for (line in lines) {
                assertTrue("$line in\n$text", line in text)
            }
        } finally {
            file.delete()
        }
    }
}
