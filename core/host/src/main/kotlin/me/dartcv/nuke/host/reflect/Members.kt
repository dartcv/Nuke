package me.dartcv.nuke.host.reflect

import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Optional
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads and calls members of host objects by name, for classes whose names are obfuscated while their members are not. Found
 * members are remembered per class for as long as the class exists.
 */
object Members {
    private class Known {
        val methods = ConcurrentHashMap<String, List<Method>>()
        val fields = ConcurrentHashMap<String, Optional<Field>>()
    }

    private val known = WeakHashMap<Class<*>, Known>()

    /**
     * Calls the method [name] that takes [arguments], public or not, inherited or not; the class itself comes before its
     * parents. Throws what the host's method throws.
     */
    fun call(owner: Any, name: String, vararg arguments: Any?): Any? {
        val method = methodOrNull(owner, name, arguments) ?: throw NoSuchMethodException("${owner.javaClass.name}.$name with ${arguments.size} arguments")
        return invoke(method, owner, *arguments)
    }

    /** Calls [method], which a query found, and throws what the host's method throws; [owner] is null for a static one. */
    fun invoke(method: Method, owner: Any?, vararg arguments: Any?): Any? = try {
        method.apply { isAccessible = true }.invoke(owner, *arguments)
    } catch (e: InvocationTargetException) {
        throw e.targetException
    }

    /** The value of the field [name], public or not, inherited or not; null when it is null or there is no such field. */
    fun fieldOrNull(owner: Any, name: String): Any? = fieldNamed(owner, name)?.get(owner)

    /** Sets the field [name], public or not, inherited or not. */
    fun set(owner: Any, name: String, value: Any?) {
        val field = fieldNamed(owner, name) ?: throw NoSuchFieldException("${owner.javaClass.name}.$name")
        field.set(owner, value)
    }

    private fun fieldNamed(owner: Any, name: String): Field? =
        knownOf(owner.javaClass).fields.getOrPut(name) { Optional.ofNullable(findField(owner.javaClass, name)) }.orElse(null)

    private fun methodOrNull(owner: Any, name: String, arguments: Array<out Any?>): Method? =
        knownOf(owner.javaClass).methods.getOrPut("$name/${arguments.size}") { findMethods(owner.javaClass, name, arguments.size) }
            .firstOrNull { method -> method.parameterTypes.indices.all { accepts(method.parameterTypes[it], arguments[it]) } }

    private fun accepts(type: Class<*>, value: Any?): Boolean =
        if (value == null) !type.isPrimitive else type.kotlin.javaObjectType.isInstance(value)

    private fun knownOf(type: Class<*>): Known = synchronized(known) { known.getOrPut(type, ::Known) }

    private fun findMethods(type: Class<*>, name: String, count: Int): List<Method> =
        (superclasses(type).flatMap { it.declaredMethods.asSequence() } + type.methods).filter { it.name == name && it.parameterCount == count }.toList()
            // A bridge method leads to the same code with a wider type.
            .sortedBy { it.isBridge }

    private fun findField(type: Class<*>, name: String): Field? =
        superclasses(type).flatMap { it.declaredFields.asSequence() }.firstOrNull { it.name == name && !Modifier.isStatic(it.modifiers) }
            ?.apply { isAccessible = true }

    private fun superclasses(type: Class<*>): Sequence<Class<*>> = generateSequence(type) { it.superclass }
}
