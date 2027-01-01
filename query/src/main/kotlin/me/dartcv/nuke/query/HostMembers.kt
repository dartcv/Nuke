package me.dartcv.nuke.query

import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * A method or constructor of a host class whose name is known, found by reflection (docs/06 section 2). [signature] is
 * written as in Java:
 *
 *     void openWithOtherApp(android.app.Activity, String)
 *     private boolean *(float, String)
 *     int getNotificationUnreadCount(...)
 *     <init>(android.content.Context, Class)
 *
 * `*` stands for an obfuscated name or any one type, `(...)` for any parameters. A type without a package is in java.lang;
 * a nested one is "java.util.Map$Entry". The modifiers named must be there, others may be. A method that is named may be
 * inherited. A changed signature makes the cached result stale by itself.
 */
abstract class HostMethod(val className: String, val signature: String) :
    SingleMethodQuery(versionOf("$className#$signature")) {
    internal val pattern = MethodPattern.parse(signature)
}

/** A host class whose name is known. */
abstract class HostClass(val className: String) : SingleClassQuery(versionOf(className))

/**
 * A field of a host class whose name is known, found by reflection. [declaration] is written as in Java, by the rules of
 * [HostMethod]:
 *
 *     static * INSTANCE
 *     private java.util.List *
 */
abstract class HostField(val className: String, val declaration: String) : SingleFieldQuery(versionOf("$className#$declaration")) {
    internal val pattern = FieldPattern.parse(declaration)
}

private fun versionOf(text: String): Int = (text.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)

/** What methods and fields have in common: modifiers, a type and a name; null stands for "any". */
private class Declaration(val modifiers: Int, val type: String?, val name: String?) {
    companion object {
        private val NAME = Regex("""[\w$]+""")
        private val TYPE = Regex("""([\w$]+(?:\.[\w$]+)*)((?:\[])*)""")
        private val PRIMITIVES = setOf("void", "boolean", "byte", "char", "short", "int", "long", "float", "double")
        private val MODIFIERS = mapOf(
            "public" to Modifier.PUBLIC, "protected" to Modifier.PROTECTED, "private" to Modifier.PRIVATE,
            "static" to Modifier.STATIC, "final" to Modifier.FINAL, "abstract" to Modifier.ABSTRACT,
            "synchronized" to Modifier.SYNCHRONIZED, "native" to Modifier.NATIVE, "volatile" to Modifier.VOLATILE,
            "transient" to Modifier.TRANSIENT,
        )

        /** [untyped] is a name that has no type before it. */
        fun parse(text: String, untyped: String? = null): Declaration {
            val words = text.trim().split(Regex("\\s+")).toMutableList()
            val name = words.removeAt(words.lastIndex)
            require(name == untyped || name == "*" || NAME.matches(name)) { "Bad name '$name' in: $text" }
            val type = if (name == untyped) null else type(requireNotNull(words.removeLastOrNull()) { "No type in: $text" })
            val modifiers = words.fold(0) { bits, word -> bits or requireNotNull(MODIFIERS[word]) { "Unknown modifier '$word' in: $text" } }
            return Declaration(modifiers, type, name.takeIf { it != "*" })
        }

        fun type(text: String): String? {
            if (text == "*") return null
            val (name, array) = requireNotNull(TYPE.matchEntire(text)) { "Bad type '$text'" }.destructured
            return (if ('.' in name || name in PRIMITIVES) name else "java.lang.$name") + array
        }

        fun accepts(wanted: String?, type: Class<*>): Boolean = wanted == null || wanted == sourceName(type)

        private fun sourceName(type: Class<*>): String = type.componentType?.let { sourceName(it) + "[]" } ?: type.name
    }
}

/** A parsed [HostField.declaration]. */
internal class FieldPattern private constructor(private val declaration: Declaration) {
    val name: String? get() = declaration.name

    fun matches(target: Field): Boolean = (name == null || name == target.name) &&
        target.modifiers and declaration.modifiers == declaration.modifiers && Declaration.accepts(declaration.type, target.type)

    companion object {
        fun parse(text: String): FieldPattern = FieldPattern(Declaration.parse(text).also { require(it.type != "void") { "A void field: $text" } })
    }
}

/** A parsed [HostMethod.signature]; null stands for "any". */
internal class MethodPattern private constructor(private val declaration: Declaration, private val parameters: List<String?>?) {
    val name: String? get() = declaration.name
    val isConstructor: Boolean get() = name == INIT

    fun matches(target: Executable): Boolean =
        fits(target) && target.modifiers and declaration.modifiers == declaration.modifiers && acceptsAll(target.parameterTypes)

    private fun fits(target: Executable): Boolean =
        if (target is Method) !isConstructor && (name == null || name == target.name) && Declaration.accepts(declaration.type, target.returnType)
        else isConstructor

    private fun acceptsAll(types: Array<Class<*>>): Boolean =
        parameters == null || parameters.size == types.size && parameters.indices.all { Declaration.accepts(parameters[it], types[it]) }

    companion object {
        private const val INIT = "<init>"
        private val SHAPE = Regex("""([^()]+)\(([^()]*)\)""")

        fun parse(signature: String): MethodPattern {
            val (head, inside) = requireNotNull(SHAPE.matchEntire(signature.trim())) { "No parameter list in: $signature" }.destructured
            val parameters = when (inside.trim()) {
                "" -> emptyList()
                "..." -> null
                else -> inside.split(',').map { Declaration.type(it.trim()) }
            }
            require(parameters == null || "void" !in parameters) { "A void parameter in: $signature" }
            return MethodPattern(Declaration.parse(head, untyped = INIT), parameters)
        }
    }
}
