package me.dartcv.nuke.query

import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * The results a feature or handler declared (docs/06 section 8). Asking for an undeclared query throws
 * UndeclaredQueryException, for an unavailable one IllegalStateException. Read them once while installing.
 */
interface QueryResults {
    fun isAvailable(query: Query): Boolean
    fun clazz(query: SingleClassQuery): Class<*>
    fun method(query: SingleMethodQuery): Method
    fun constructor(query: SingleMethodQuery): Constructor<*>

    /** A method or a constructor, for a query that finds the one or the other depending on the version of WeChat. */
    fun executable(query: SingleMethodQuery): Executable

    /** Accessible. */
    fun field(query: SingleFieldQuery): Field
    fun methods(query: MethodsQuery): List<Method>
}
