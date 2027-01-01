package checks

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DexClassesTest {
    /** Class 0 implements type 1 and declares [methods] (0 or 1) virtual methods if [methods] is not negative. */
    private fun fakeDex(vararg descriptors: String, methods: Int = -1): ByteArray {
        val n = descriptors.size
        val stringIdsOff = 0x70
        val typeIdsOff = stringIdsOff + 4 * n
        val classDefsOff = typeIdsOff + 4 * n
        val dataOff = classDefsOff + 32 * n
        val data = descriptors.map { byteArrayOf(it.length.toByte()) + it.toByteArray(Charsets.US_ASCII) + byteArrayOf(0) }
        val buf = ByteBuffer.allocate(dataOff + data.sumOf { it.size } + 32).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("dex\n035\u0000".toByteArray(Charsets.US_ASCII))
        buf.putInt(0x38, n).putInt(0x3C, stringIdsOff)
        buf.putInt(0x40, n).putInt(0x44, typeIdsOff)
        buf.putInt(0x60, n).putInt(0x64, classDefsOff)
        var offset = dataOff
        data.forEachIndexed { i, bytes ->
            buf.putInt(stringIdsOff + 4 * i, offset)
            buf.putInt(typeIdsOff + 4 * i, i)
            buf.putInt(classDefsOff + 32 * i, i)
            buf.position(offset)
            buf.put(bytes)
            offset += bytes.size
        }
        if (methods >= 0) {
            val list = (offset + 3) / 4 * 4
            buf.putInt(list, 1).putShort(list + 4, 1)
            buf.putInt(classDefsOff + 12, list).putInt(classDefsOff + 24, list + 16)
            // One method_id: class 0, proto 0, name 1.
            buf.putInt(0x58, 1).putInt(0x5C, list + 8).putInt(list + 12, 1)
            // Counts of static fields, instance fields, direct methods and virtual methods.
            buf.position(list + 16)
            buf.put(byteArrayOf(0, 0, 0, methods.toByte()))
            // Index, flags and code of each virtual method.
            repeat(methods) { buf.put(byteArrayOf(0, 1, 0)) }
        }
        return buf.array()
    }

    @Test fun readsDefinedClasses() = assertEquals(listOf("Lnk/a;", "Lme/dartcv/nuke/B;"),
        DexClasses.definedClasses(fakeDex("Lnk/a;", "Lme/dartcv/nuke/B;")))
    @Test fun readsInterfacesAndMethods() {
        val c = DexClasses.read(fakeDex("Lnk/a;", "Lcom/ss/Callback;", methods = 1)).first()
        assertEquals(listOf("Lcom/ss/Callback;"), c.interfaces)
        assertEquals("the method is named by string 1", listOf("Lcom/ss/Callback;"), c.virtualMethods)
        assertEquals(emptyList<String>(), DexClasses.read(fakeDex("Lnk/a;", "Lx/I;", methods = 0)).first().virtualMethods)
    }

    @Test fun readsReferencesToMethods() {
        assertEquals(setOf("Lnk/a;.Lcom/ss/Callback;"), DexClasses.methodReferences(fakeDex("Lnk/a;", "Lcom/ss/Callback;", methods = 1)))
        assertEquals(emptySet<String>(), DexClasses.methodReferences(fakeDex("Lnk/a;")))
    }

    @Test fun emptyDexHasNoClasses() = assertEquals(emptyList<String>(), DexClasses.definedClasses(fakeDex()))
    @Test fun rejectsNonDex() { assertThrows(IllegalArgumentException::class.java) { DexClasses.definedClasses(ByteArray(0x70)) } }
}
