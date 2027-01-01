package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Method

internal object CallValidation {
    private val BOXES: Map<Class<*>, Class<*>> =
        listOf(Boolean::class, Byte::class, Char::class, Short::class, Int::class, Long::class, Float::class, Double::class)
            .associate { it.javaPrimitiveType!! to it.javaObjectType }

    fun arguments(target: Executable, args: Array<Any?>) {
        require(args.size == target.parameterCount) {
            "Expected ${target.parameterCount} arguments for $target, got ${args.size}"
        }
        args.forEachIndexed { index, value -> argument(target, index, value) }
    }

    fun argument(target: Executable, index: Int, value: Any?) {
        require(index in 0 until target.parameterCount) { "No argument $index for $target" }
        require(accepts(target.parameterTypes[index], value)) {
            "Argument $index of $target cannot take ${describe(value)}"
        }
    }

    fun returned(target: Executable, value: Any?) {
        val ok = when (target) {
            is Constructor<*> -> value == null
            is Method -> if (target.returnType == Void.TYPE) value == null else accepts(target.returnType, value)
        }
        require(ok) { "$target cannot return ${describe(value)}" }
    }

    private fun accepts(type: Class<*>, value: Any?): Boolean =
        if (type.isPrimitive) value != null && BOXES[type] == value.javaClass
        else value == null || type.isInstance(value)

    private fun describe(value: Any?): String = value?.javaClass?.name ?: "null"
}
