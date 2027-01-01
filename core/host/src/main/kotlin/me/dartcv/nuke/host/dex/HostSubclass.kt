package me.dartcv.nuke.host.dex

import android.annotation.SuppressLint
import dalvik.system.InMemoryDexClassLoader
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * A class made at run time that extends [parent], a class of WeChat that no Proxy can stand in for (docs/12 section 3).
 * Calls of the [overridden] methods go to the handler given to [newInstance]; they take only objects and return nothing, a
 * boolean or an object. Keep one of these and make many instances.
 */
class HostSubclass(parent: Class<*>, parameters: List<Class<*>>, overridden: List<Method>) {
    private val constructor: Constructor<*>

    init {
        val name = "me.dartcv.nuke.generated.Subclass${COUNT.incrementAndGet()}"
        val dex = SubclassDex(name, parent, parameters, overridden).toByteArray()
        @SuppressLint("UnsafeDynamicallyLoadedCode")
        val type = InMemoryDexClassLoader(ByteBuffer.wrap(dex), parent.classLoader).loadClass(name)
        type.getField(SubclassDex.METHODS).set(null, overridden.toTypedArray())
        constructor = type.getConstructor(*parameters.toTypedArray(), InvocationHandler::class.java)
    }

    /** Throws what the parent's constructor throws. [handler] may be called before this returns. */
    fun newInstance(handler: InvocationHandler, vararg arguments: Any?): Any = try {
        constructor.newInstance(*arguments, handler)
    } catch (e: InvocationTargetException) {
        throw e.targetException
    }

    private companion object {
        val COUNT = AtomicInteger()
    }
}
