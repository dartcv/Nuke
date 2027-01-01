package me.dartcv.nuke.query.resolve

/** A dex member; [parameters] is null for a field, and types are named as Class.getName does. */
internal data class MemberDescriptor(val owner: String, val name: String, val parameters: List<String>?, val type: String)

/** Parses dex descriptors; malformed ones throw IllegalArgumentException. */
internal object Descriptors {
    private const val ARROW = "->"
    private val PRIMITIVES = mapOf(
        'Z' to "boolean", 'B' to "byte", 'C' to "char", 'S' to "short", 'I' to "int", 'J' to "long", 'F' to "float", 'D' to "double",
    )

    fun className(descriptor: String): String {
        val cursor = Cursor(descriptor)
        require(descriptor.startsWith("L") || descriptor.startsWith("[")) { "Not a class descriptor: $descriptor" }
        return cursor.type().also { cursor.end() }
    }

    fun member(descriptor: String): MemberDescriptor {
        val arrow = descriptor.indexOf(ARROW)
        require(arrow > 0) { "Not a member descriptor: $descriptor" }
        val owner = className(descriptor.substring(0, arrow))
        val rest = descriptor.substring(arrow + ARROW.length)
        val split = rest.indexOfAny(charArrayOf('(', ':'))
        require(split > 0) { "Malformed member descriptor: $descriptor" }
        val name = rest.substring(0, split)
        val cursor = Cursor(rest, split + 1)
        if (rest[split] == ':') return MemberDescriptor(owner, name, null, cursor.type()).also { cursor.end() }
        val parameters = mutableListOf<String>()
        while (!cursor.take(')')) parameters += cursor.type()
        val type = if (cursor.take('V')) "void" else cursor.type()
        cursor.end()
        return MemberDescriptor(owner, name, parameters, type)
    }

    private class Cursor(private val text: String, private var at: Int = 0) {
        fun take(c: Char): Boolean = (text.getOrNull(at) == c).also { if (it) at++ }

        fun end() = require(at == text.length) { "Malformed descriptor: $text" }

        fun type(): String {
            val start = at
            while (text.getOrNull(at) == '[') at++
            val array = at > start
            val c = requireNotNull(text.getOrNull(at)) { "Malformed descriptor: $text" }
            if (c != 'L') {
                val primitive = requireNotNull(PRIMITIVES[c]) { "Malformed descriptor: $text" }
                at++
                return if (array) text.substring(start, at) else primitive
            }
            val end = text.indexOf(';', at)
            require(end > at + 1) { "Malformed descriptor: $text" }
            val name = text.substring(if (array) start else at + 1, if (array) end + 1 else end).replace('/', '.')
            at = end + 1
            return name
        }
    }
}
