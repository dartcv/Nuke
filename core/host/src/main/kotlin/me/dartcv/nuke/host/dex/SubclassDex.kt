package me.dartcv.nuke.host.dex

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32

/**
 * Writes a DEX file with one class, which extends another one and hands the calls of some methods to an InvocationHandler:
 *
 *     public class [name] extends parent {
 *         public static Method[] methods;
 *         public InvocationHandler handler;
 *         public [name](…, InvocationHandler handler) { this.handler = handler; super(…); }
 *         public R overridden(…) { return (R) handler.invoke(this, methods[i], new Object[] {…}); }
 *     }
 *
 * The handler is set first, since a parent may call its own methods while it is constructed.
 */
internal class SubclassDex(
    private val name: String, private val parent: Class<*>, private val parameters: List<Class<*>>, private val overridden: List<Method>,
) {
    private class Proto(val result: String, val parameters: List<String>)
    private class Member(val owner: String, val name: String, val type: String?, val proto: Proto?)

    private val self = "L${name.replace('.', '/')};"
    private val superType = descriptor(parent)

    private val handlerField = Member(self, HANDLER, INVOCATION_HANDLER, null)
    private val methodsField = Member(self, METHODS, "[$METHOD", null)
    private val superConstructor = Member(superType, INIT, null, Proto("V", parameters.map(::descriptor)))
    private val constructor = Member(self, INIT, null, Proto("V", parameters.map(::descriptor) + INVOCATION_HANDLER))
    private val invoke = Member(INVOCATION_HANDLER, "invoke", null, Proto(OBJECT, listOf(OBJECT, METHOD, "[$OBJECT")))
    private val unbox = Member(BOOLEAN, "booleanValue", null, Proto("Z", emptyList()))
    private val overrides = overridden.map { Member(self, it.name, null, Proto(descriptor(it.returnType), it.parameterTypes.map(::descriptor))) }

    init {
        // An instance field can only be set through one of the first 16 registers.
        require(words(parameters) <= 13) { "Too many constructor arguments" }
        require(overridden.isNotEmpty()) { "Nothing to override" }
        for (m in overridden) {
            require(m.parameterTypes.none { it.isPrimitive } && m.parameterCount < 200) { "Only objects can be handed over: $m" }
            require(!m.returnType.isPrimitive || m.returnType == Void.TYPE || m.returnType == Boolean::class.javaPrimitiveType) { "Unsupported result: $m" }
        }
    }

    private val fields = listOf(handlerField, methodsField)
    private val methods = listOf(superConstructor, constructor, invoke, unbox) + overrides

    private val types: List<String> = (
        methods.flatMap { listOf(it.owner, it.proto!!.result) + it.proto.parameters } + fields.flatMap { listOf(it.owner, it.type!!) } + "[$OBJECT"
        ).distinct().sorted()
    private val typeIndex = types.withIndex().associate { it.value to it.index }

    private val protos: List<Proto> = methods.map { it.proto!! }.distinctBy(::key).sortedWith(
        Comparator { a, b -> compareLists(listOf(typeOf(a.result)) + a.parameters.map(::typeOf), listOf(typeOf(b.result)) + b.parameters.map(::typeOf)) },
    )
    private val protoIndex = protos.withIndex().associate { key(it.value) to it.index }

    private val strings: List<String> = (types + protos.map(::shorty) + (methods + fields).map { it.name }).distinct().sorted()
    private val stringIndex = strings.withIndex().associate { it.value to it.index }

    private val fieldIndex = index(fields) { listOf(typeOf(it.owner), stringIndex.getValue(it.name), typeOf(it.type!!)) }
    private val methodIndex = index(methods) { listOf(typeOf(it.owner), stringIndex.getValue(it.name), protoIndex.getValue(key(it.proto!!))) }

    fun toByteArray(): ByteArray {
        val sections = ArrayList<IntArray>()
        val head = HEADER_SIZE
        val typeIds = head + 4 * strings.size
        val protoIds = typeIds + 4 * types.size
        val fieldIds = protoIds + 12 * protos.size
        val methodIds = fieldIds + 8 * fieldIndex.size
        val classDefs = methodIds + 8 * methodIndex.size
        val dataStart = classDefs + 32

        val data = Output(dataStart)
        val codes = LinkedHashMap<Member, Int>()
        val codeStart = data.position
        codes[constructor] = data.position.also { constructorCode(data) }
        overrides.forEachIndexed { i, member -> codes[member] = data.align().also { overriddenCode(data, member, overridden[i], i) } }
        val lists = protos.map { it.parameters }.filter { it.isNotEmpty() }.distinct()
        val listStart = data.align()
        val listOffsets = lists.associateWith { list ->
            data.align().also {
                data.int(list.size)
                list.forEach { type -> data.short(typeOf(type)) }
            }
        }
        val stringStart = data.position
        val stringOffsets = strings.map { text -> data.position.also { data.text(text) } }
        val classData = data.position
        data.uleb(1).uleb(1).uleb(1).uleb(overrides.size)
        data.uleb(fieldIndex.getValue(methodsField)).uleb(PUBLIC or STATIC)
        data.uleb(fieldIndex.getValue(handlerField)).uleb(PUBLIC)
        data.uleb(methodIndex.getValue(constructor)).uleb(PUBLIC or CONSTRUCTOR).uleb(codes.getValue(constructor))
        var last = 0
        for (member in overrides.sortedBy(methodIndex::getValue)) {
            val index = methodIndex.getValue(member)
            data.uleb(index - last).uleb(PUBLIC).uleb(codes.getValue(member))
            last = index
        }
        val map = data.align()

        sections += intArrayOf(0x0000, 1, 0)
        sections += intArrayOf(0x0001, strings.size, head)
        sections += intArrayOf(0x0002, types.size, typeIds)
        sections += intArrayOf(0x0003, protos.size, protoIds)
        sections += intArrayOf(0x0004, fieldIndex.size, fieldIds)
        sections += intArrayOf(0x0005, methodIndex.size, methodIds)
        sections += intArrayOf(0x0006, 1, classDefs)
        sections += intArrayOf(0x2001, codes.size, codeStart)
        sections += intArrayOf(0x1001, lists.size, listStart)
        sections += intArrayOf(0x2002, strings.size, stringStart)
        sections += intArrayOf(0x2000, 1, classData)
        sections += intArrayOf(0x1000, 1, map)
        data.int(sections.size)
        for ((type, count, offset) in sections) data.short(type).short(0).int(count).int(offset)

        val ids = Output(HEADER_SIZE)
        stringOffsets.forEach(ids::int)
        types.forEach { ids.int(stringIndex.getValue(it)) }
        protos.forEach { ids.int(stringIndex.getValue(shorty(it))).int(typeOf(it.result)).int(listOffsets[it.parameters] ?: 0) }
        for (f in fieldIndex.entries.sortedBy { it.value }.map { it.key }) ids.short(typeOf(f.owner)).short(typeOf(f.type!!)).int(stringIndex.getValue(f.name))
        for (m in methodIndex.entries.sortedBy { it.value }.map { it.key }) {
            ids.short(typeOf(m.owner)).short(protoIndex.getValue(key(m.proto!!))).int(stringIndex.getValue(m.name))
        }
        ids.int(typeOf(self)).int(PUBLIC).int(typeOf(superType)).int(0).int(-1).int(0).int(classData).int(0)
        check(ids.position == dataStart)

        val size = data.position
        val file = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        file.put("dex\n035\u0000".toByteArray(Charsets.ISO_8859_1)).position(32)
        file.putInt(size).putInt(HEADER_SIZE).putInt(0x12345678).putInt(0).putInt(0).putInt(map)
        for (section in sections.subList(1, 7)) file.putInt(section[1]).putInt(section[2])
        file.putInt(size - dataStart).putInt(dataStart)
        file.put(ids.bytes()).put(data.bytes())
        val bytes = file.array()
        MessageDigest.getInstance("SHA-1").apply { update(bytes, 32, size - 32) }.digest().copyInto(bytes, 12)
        file.putInt(8, Adler32().apply { update(bytes, 12, size - 12) }.value.toInt())
        return bytes
    }

    /** v0 is this, then come the arguments; there are no other registers. */
    private fun constructorCode(out: Output) {
        val arguments = 1 + words(parameters)
        code(out, registers = arguments + 1, inputs = arguments + 1, outputs = arguments) {
            short(0x5b or (arguments shl 8)).short(fieldIndex.getValue(handlerField))
            short(0x76 or (arguments shl 8)).short(methodIndex.getValue(superConstructor)).short(0)
            short(0x0e)
        }
    }

    /** v0 to v3 are the handler and its arguments, v4 is a number; this and the arguments follow. */
    private fun overriddenCode(out: Output, member: Member, method: Method, index: Int) {
        val count = method.parameterCount
        code(out, registers = LOCALS + 1 + count, inputs = 1 + count, outputs = 4) {
            short(0x08 or (1 shl 8)).short(LOCALS)
            short(0x13 or (4 shl 8)).short(count)
            short(0x23 or (3 shl 8) or (4 shl 12)).short(typeOf("[$OBJECT"))
            for (i in 0 until count) {
                short(0x13 or (4 shl 8)).short(i)
                short(0x4d or (LOCALS + 1 + i shl 8)).short(3 or (4 shl 8))
            }
            short(0x62 or (2 shl 8)).short(fieldIndex.getValue(methodsField))
            short(0x13 or (4 shl 8)).short(index)
            short(0x46 or (2 shl 8)).short(2 or (4 shl 8))
            short(0x54 or (1 shl 12)).short(fieldIndex.getValue(handlerField))
            short(0x72 or (4 shl 12)).short(methodIndex.getValue(invoke)).short(0x3210)
            when (val result = member.proto!!.result) {
                "V" -> short(0x0e)
                "Z" -> {
                    short(0x0c).short(0x1f).short(typeOf(BOOLEAN))
                    short(0x6e or (1 shl 12)).short(methodIndex.getValue(unbox)).short(0)
                    short(0x0a).short(0x0f)
                }
                else -> short(0x0c).short(0x1f).short(typeOf(result)).short(0x11)
            }
        }
    }

    private fun code(out: Output, registers: Int, inputs: Int, outputs: Int, instructions: Output.() -> Unit) {
        val body = Output(0).apply(instructions).bytes()
        out.short(registers).short(inputs).short(outputs).short(0).int(0).int(body.size / 2).raw(body)
    }

    private fun typeOf(descriptor: String): Int = typeIndex.getValue(descriptor)

    private fun key(proto: Proto): String = proto.parameters.joinToString("", "(", ")") + proto.result

    private fun shorty(proto: Proto): String = (listOf(proto.result) + proto.parameters).joinToString("") { if (it.length > 1) "L" else it }

    private fun index(members: List<Member>, key: (Member) -> List<Int>): Map<Member, Int> =
        members.sortedWith { a, b -> compareLists(key(a), key(b)) }.withIndex().associate { it.value to it.index }

    private fun compareLists(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return a.size.compareTo(b.size)
    }

    private class Output(private val start: Int) {
        private val out = ByteArrayOutputStream()
        val position: Int get() = start + out.size()

        fun short(value: Int) = apply {
            out.write(value)
            out.write(value ushr 8)
        }

        fun int(value: Int) = apply { short(value).short(value ushr 16) }
        fun raw(value: ByteArray) = apply { out.write(value, 0, value.size) }

        fun uleb(value: Int) = apply {
            var rest = value
            while (rest ushr 7 != 0) {
                out.write(rest and 0x7F or 0x80)
                rest = rest ushr 7
            }
            out.write(rest)
        }

        /** Modified UTF-8 after the length in UTF-16 units. */
        fun text(value: String) = apply {
            uleb(value.length)
            val encoded = ByteArrayOutputStream().also { DataOutputStream(it).writeUTF(value) }.toByteArray()
            out.write(encoded, 2, encoded.size - 2)
            out.write(0)
        }

        /** The next position that a table may start at. */
        fun align(): Int {
            while (position % 4 != 0) out.write(0)
            return position
        }

        fun bytes(): ByteArray = out.toByteArray()
    }

    companion object {
        const val HANDLER = "handler"
        const val METHODS = "methods"
        private const val INIT = "<init>"
        private const val OBJECT = "Ljava/lang/Object;"
        private const val BOOLEAN = "Ljava/lang/Boolean;"
        private const val METHOD = "Ljava/lang/reflect/Method;"
        private const val INVOCATION_HANDLER = "Ljava/lang/reflect/InvocationHandler;"
        private const val HEADER_SIZE = 0x70
        private const val LOCALS = 5
        private const val PUBLIC = 0x1
        private const val STATIC = 0x8
        private const val CONSTRUCTOR = 0x10000

        fun descriptor(type: Class<*>): String = when (type) {
            Void.TYPE -> "V"
            Boolean::class.javaPrimitiveType -> "Z"
            Byte::class.javaPrimitiveType -> "B"
            Short::class.javaPrimitiveType -> "S"
            Char::class.javaPrimitiveType -> "C"
            Int::class.javaPrimitiveType -> "I"
            Long::class.javaPrimitiveType -> "J"
            Float::class.javaPrimitiveType -> "F"
            Double::class.javaPrimitiveType -> "D"
            else -> type.name.replace('.', '/').let { if (type.isArray) it else "L$it;" }
        }

        /** A long and a double take two registers. */
        private fun words(types: List<Class<*>>): Int = types.sumOf<Class<*>> { if (descriptor(it) in listOf("J", "D")) 2 else 1 }
    }
}
