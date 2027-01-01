package checks

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A class in a dex file; types are descriptors such as "Lnk/a;". */
class DexClass(
    val name: String,
    val superclass: String?,
    val isAbstract: Boolean,
    val interfaces: List<String>,
    val virtualMethods: List<String>,
    /** Static and private methods, and constructors. */
    val directMethods: List<String> = emptyList(),
)

/** Reads the classes a dex file defines, without a dex library. */
object DexClasses {
    private const val ACC_ABSTRACT = 0x400
    private const val NO_INDEX = -1
    private val MAGIC = "dex\n".toByteArray(Charsets.US_ASCII)

    /** Type descriptors of the classes defined in [dex], such as "Lnk/a;". */
    fun definedClasses(dex: ByteArray): List<String> = read(dex).map { it.name }

    fun read(dex: ByteArray): List<DexClass> {
        val buf = open(dex)
        val stringIdsOff = buf.getInt(0x3C)
        val typeIdsOff = buf.getInt(0x44)
        val classDefsSize = buf.getInt(0x60)
        val classDefsOff = buf.getInt(0x64)
        val methodIdsOff = buf.getInt(0x5C)
        fun string(index: Int) = readString(dex, buf.getInt(stringIdsOff + 4 * index))
        fun type(index: Int) = string(buf.getInt(typeIdsOff + 4 * index))
        return List(classDefsSize) { i ->
            val def = classDefsOff + 32 * i
            val interfaces = buf.getInt(def + 12)
            val data = buf.getInt(def + 24)
            val (direct, virtual) = if (data == 0) emptyList<Int>() to emptyList() else methods(dex, data)
            fun names(indexes: List<Int>) = indexes.map { string(buf.getInt(methodIdsOff + 8 * it + 4)) }
            DexClass(
                type(buf.getInt(def)), buf.getInt(def + 8).takeIf { it != NO_INDEX }?.let(::type), buf.getInt(def + 4) and ACC_ABSTRACT != 0,
                if (interfaces == 0) emptyList() else List(buf.getInt(interfaces)) { type(buf.getShort(interfaces + 4 + 2 * it).toInt() and 0xFFFF) },
                names(virtual), names(direct),
            )
        }
    }

    /** Every method that code in [dex] names, its own and those of others, such as "Lnk/a;.b". */
    fun methodReferences(dex: ByteArray): Set<String> {
        val buf = open(dex)
        val typeIdsOff = buf.getInt(0x44)
        val methodIdsOff = buf.getInt(0x5C)
        fun string(index: Int) = readString(dex, buf.getInt(buf.getInt(0x3C) + 4 * index))
        return (0 until buf.getInt(0x58)).mapTo(mutableSetOf()) { i ->
            val method = methodIdsOff + 8 * i
            val type = buf.getShort(method).toInt() and 0xFFFF
            "${string(buf.getInt(typeIdsOff + 4 * type))}.${string(buf.getInt(method + 4))}"
        }
    }

    private fun open(dex: ByteArray): ByteBuffer {
        require(dex.size >= 0x70 && dex.copyOfRange(0, 4).contentEquals(MAGIC)) { "Not a dex file" }
        return ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
    }

    /** Method indexes from class_data_item: four counts, then fields, direct methods and virtual methods. */
    private fun methods(dex: ByteArray, offset: Int): Pair<List<Int>, List<Int>> {
        var p = offset
        fun uleb(): Int {
            var value = 0
            var shift = 0
            do {
                val b = dex[p++].toInt()
                value = value or ((b and 0x7F) shl shift)
                shift += 7
            } while (b and 0x80 != 0)
            return value
        }
        val fields = uleb() + uleb()
        val direct = uleb()
        val virtual = uleb()
        repeat(fields * 2) { uleb() }
        fun list(size: Int): List<Int> {
            var index = 0
            return List(size) {
                index += uleb() // the difference from the one before
                repeat(2) { uleb() } // access flags, code
                index
            }
        }
        return list(direct) to list(virtual)
    }

    private fun readString(dex: ByteArray, offset: Int): String {
        var p = offset
        while (dex[p].toInt() and 0x80 != 0) p++ // uleb128 length, in UTF-16 units
        p++
        val start = p
        while (dex[p] != 0.toByte()) p++
        return String(dex, start, p - start, Charsets.UTF_8)
    }
}
