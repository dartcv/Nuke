package me.dartcv.nuke.host.reflect

import java.lang.reflect.Method
import java.lang.reflect.Proxy

/** Objects that implement an interface of WeChat. */
object HostProxy {
    /** [onCall] gets every call of a method of [type]; null stands for 0, false or Unit where the method returns such. */
    fun create(type: Class<*>, onCall: (method: Method, arguments: Array<Any?>) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, arguments ->
            when {
                method.declaringClass != Any::class.java -> onCall(method, arguments ?: emptyArray()) ?: zero(method.returnType)
                method.name == "hashCode" -> System.identityHashCode(proxy)
                method.name == "equals" -> proxy === arguments[0]
                else -> "Nuke${type.simpleName}"
            }
        }

    private fun zero(type: Class<*>): Any? = when {
        type == Void.TYPE -> null
        // An array of numbers starts with zeros.
        type.isPrimitive -> java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(type, 1), 0)
        // WeChat has its own copy of Kotlin.
        type.name == "kotlin.Unit" -> type.getField("INSTANCE").get(null)
        else -> null
    }
}
