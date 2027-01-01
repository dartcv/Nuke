package me.dartcv.nuke.query.resolve

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.query.Query
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method

/** Turns cached descriptors into reflection objects of the host's [loader]. Classes are not initialized. */
class Resolver(private val loader: ClassLoader) {
    /**
     * A Class, Method, Constructor or Field per descriptor; those of known classes need none. A field is there to be read and
     * written, so it is accessible already. Throws ReflectiveOperationException.
     */
    fun resolve(query: Query, descriptors: List<String>): List<Any> = reflecting {
        when (query) {
            is ClassQuery -> descriptors.map { type(Descriptors.className(it)) }
            is MethodQuery, is MethodsQuery -> descriptors.map { executable(Descriptors.member(it)) }
            is FieldQuery -> descriptors.map { field(Descriptors.member(it)).apply { isAccessible = true } }
            is HostClass -> listOf(type(query.className))
            is HostMethod -> listOf(single(candidates(query), query.className, query.signature))
            is HostField -> listOf(single(candidates(query), query.className, query.declaration).apply { isAccessible = true })
        }
    }

    private fun type(name: String): Class<*> = PRIMITIVES[name] ?: Class.forName(name, false, loader)

    private fun executable(d: MemberDescriptor): Executable {
        val parameters = requireNotNull(d.parameters) { "Not a method: $d" }.map(::type)
        val owner = type(d.owner)
        if (d.name == INIT) return owner.getDeclaredConstructor(*parameters.toTypedArray())
        val returns = type(d.type)
        // Bridge methods share name and parameters with the method they call, so the return type decides.
        return owner.declaredMethods.firstOrNull {
            it.name == d.name && it.returnType == returns && it.parameterTypes.contentEquals(parameters.toTypedArray())
        } ?: throw NoSuchMethodException("${d.owner}.${d.name}${d.parameters}${d.type}")
    }

    private fun field(d: MemberDescriptor): Field {
        require(d.parameters == null) { "Not a field: $d" }
        val wanted = type(d.type)
        return type(d.owner).declaredFields.firstOrNull { it.name == d.name && it.type == wanted }
            ?: throw NoSuchFieldException("${d.owner}.${d.name}:${d.type}")
    }

    /** What fits [query]: of a named method the nearest declaration, else what the class itself declares. A bridge leads to another method that fits. */
    fun candidates(query: HostMethod): List<Executable> = reflecting {
        val owner = type(query.className)
        val pattern = query.pattern
        when {
            pattern.isConstructor -> owner.declaredConstructors.filter(pattern::matches)
            pattern.name == null -> owner.declaredMethods.filter(pattern::matches)
            else -> hierarchy(owner).firstNotNullOfOrNull { c -> c.declaredMethods.filter(pattern::matches).ifEmpty { null } }.orEmpty()
        }.let { found -> found.filterNot { it is Method && it.isBridge }.ifEmpty { found } }
    }

    /** The same for fields. */
    fun candidates(query: HostField): List<Field> = reflecting {
        val owner = type(query.className)
        if (query.pattern.name == null) owner.declaredFields.filter(query.pattern::matches)
        else hierarchy(owner).firstNotNullOfOrNull { c -> c.declaredFields.filter(query.pattern::matches).ifEmpty { null } }.orEmpty()
    }

    private fun <T : Any> single(found: List<T>, owner: String, wanted: String): T =
        found.singleOrNull() ?: throw ReflectiveOperationException("${found.size} matches for $owner: $wanted")

    /** Where a call on [type] looks for its method: superclasses first, then interfaces, and Object for an interface too. */
    private fun hierarchy(type: Class<*>): Set<Class<*>> {
        val classes = generateSequence(type) { it.superclass }.toList()
        val found = LinkedHashSet(classes)
        fun add(interfaces: Array<Class<*>>) {
            for (i in interfaces) if (found.add(i)) add(i.interfaces)
        }
        classes.forEach { add(it.interfaces) }
        return found + Any::class.java
    }

    private inline fun <T> reflecting(block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw ReflectiveOperationException(e.message, e)
    } catch (e: LinkageError) {
        // A class exists, but one it needs does not.
        throw ReflectiveOperationException(e.toString(), e)
    }

    private companion object {
        const val INIT = "<init>"
        val PRIMITIVES: Map<String, Class<*>> = listOf<Class<*>>(
            Void.TYPE, java.lang.Boolean.TYPE, java.lang.Byte.TYPE, Character.TYPE, java.lang.Short.TYPE, Integer.TYPE,
            java.lang.Long.TYPE, java.lang.Float.TYPE, java.lang.Double.TYPE,
        ).associateBy { it.name }
    }
}
