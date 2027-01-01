package me.dartcv.nuke.query

import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindField
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.result.FieldData
import org.luckypray.dexkit.result.MethodData

/**
 * One thing to locate in the host (docs/06 section 2). Declared as an object inside a @QueryGroup object; [version]
 * changes with the matcher, which makes only this query's cached result stale.
 */
sealed class Query(val version: Int) {
    init {
        require(version >= 1) { "Query version must be at least 1" }
    }
}

/** Exactly one class, found by DexKit or by reflection. */
sealed class SingleClassQuery(version: Int) : Query(version)

/** Found by DexKit. */
abstract class ClassQuery(version: Int, val find: FindClass.(QueryContext) -> Unit) : SingleClassQuery(version)

/** Exactly one method or constructor, found by DexKit or by reflection. */
sealed class SingleMethodQuery(version: Int) : Query(version)

/** Found by DexKit. Only for what [HostMethod] cannot find: an unknown class, or a method known by what its code does. */
abstract class MethodQuery(version: Int, val find: FindMethod.(QueryContext) -> Unit) : SingleMethodQuery(version) {
    /** Whether a method that [find] matches is meant; for what no matcher can say, such as that something is not there. */
    internal open fun accepts(method: MethodData): Boolean = true
}

/** Exactly one field, found by DexKit or by reflection. */
sealed class SingleFieldQuery(version: Int) : Query(version)

/** Found by DexKit. Only for what [HostField] cannot find. */
abstract class FieldQuery(version: Int, val find: FindField.(QueryContext) -> Unit) : SingleFieldQuery(version) {
    /** The same as for a [MethodQuery]. */
    internal open fun accepts(field: FieldData): Boolean = true
}

/** As many methods as [count] allows. */
abstract class MethodsQuery(version: Int, val count: IntRange, val find: FindMethod.(QueryContext) -> Unit) : Query(version) {
    init {
        require(count.first >= 1 && !count.isEmpty()) { "A query must expect at least one result" }
    }
}

/** Results of the queries named in @DependsOn, for use in a matcher. */
interface QueryContext {
    /** The class name in source form, as DexKit's matchers take it. */
    fun className(query: ClassQuery): String
    fun descriptor(query: MethodQuery): String
    fun descriptor(query: FieldQuery): String

    /** The class that declares the method, in source form. */
    fun ownerOf(query: MethodQuery): String

    /** The types of the method's parameters, in source form. */
    fun parametersOf(query: MethodQuery): List<String>
    fun returnTypeOf(query: MethodQuery): String

    /** The method's name in this version of the host, for the same method of another class. */
    fun nameOf(query: MethodQuery): String

    /** The class that a known one extends. */
    fun superclassOf(query: HostClass): String
}
